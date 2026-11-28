package com.leonycosta.ward.alert;

import com.leonycosta.ward.alert.dto.ChannelRequest;
import com.leonycosta.ward.alert.dto.ChannelResponse;
import com.leonycosta.ward.config.Languages;
import com.leonycosta.ward.config.NotFoundException;
import com.leonycosta.ward.config.RuleViolationException;
import com.leonycosta.ward.crypto.Contexts;
import com.leonycosta.ward.crypto.Encryptor;
import com.leonycosta.ward.project.Project;
import com.leonycosta.ward.project.ProjectRepository;
import com.leonycosta.ward.user.User;
import com.leonycosta.ward.user.UserRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// Each project's alert channels: which are active and where they send to.
//
//   - WhatsApp is listed, but cannot be turned on (400).
//   - The Discord webhook must belong to Discord (https://discord.com/api/webhooks/..., also ptb. and canary., with an
//     optional ?thread_id= to post in a thread). Besides catching typos, it stops the field from becoming a way to make
//     Ward call any other address.
//   - Targets are stored encrypted (Encryptor) and only come back masked to the screen.
//   - An e-mail channel without a target uses the project owner's account e-mail.
@Service
public class ChannelService {

    private static final Pattern DISCORD_WEBHOOK =
            Pattern.compile("^https://((ptb|canary)\\.)?(discord\\.com|discordapp\\.com)/api/webhooks/\\d+/[\\w-]+(\\?thread_id=\\d+)?$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final AlertChannelRepository channels;
    private final ProjectRepository projects;
    private final UserRepository users;
    private final Encryptor encryptor;
    private final ObjectProvider<Notifier> notifiers;
    private final AlertText text;
    private final String dashboardUrl;

    public ChannelService(AlertChannelRepository channels, ProjectRepository projects, UserRepository users,
                          Encryptor encryptor, ObjectProvider<Notifier> notifiers, AlertText text,
                          @Value("${ward.dashboard-url}") String dashboardUrl) {
        this.channels = channels;
        this.projects = projects;
        this.users = users;
        this.encryptor = encryptor;
        this.notifiers = notifiers;
        this.text = text;
        this.dashboardUrl = dashboardUrl;
    }

    @Transactional(readOnly = true)
    public List<ChannelResponse> list(UUID ownerId, UUID projectId) {
        Project project = ownedBy(ownerId, projectId);
        return responses(project);
    }

    @Transactional
    public List<ChannelResponse> save(UUID ownerId, UUID projectId, List<ChannelRequest> requests) {
        Project project = ownedBy(ownerId, projectId);
        Map<ChannelType, AlertChannel> saved = byType(projectId);

        for (ChannelRequest request : requests) {
            if (request.active() && !request.type().available()) {
                throw new RuleViolationException("error.channel.whatsapp-unavailable");
            }
            AlertChannel channel = saved.computeIfAbsent(request.type(), type -> new AlertChannel(projectId, type));
            String target = request.target() == null ? null : request.target().trim();

            switch (request.type()) {
                case EMAIL -> {
                    if (target != null && !target.isEmpty() && !EMAIL.matcher(target).matches()) {
                        throw new RuleViolationException("error.channel.invalid-email");
                    }
                    // empty = go back to the account e-mail; null = keep what was saved
                    if (target != null) {
                        channel.setEncryptedTarget(target.isEmpty() ? null : encryptor.encrypt(target.toLowerCase(), context(channel)));
                    }
                }
                case DISCORD -> {
                    if (target != null && !target.isEmpty()) {
                        if (!DISCORD_WEBHOOK.matcher(target).matches()) {
                            throw new RuleViolationException("error.channel.discord-webhook");
                        }
                        channel.setEncryptedTarget(encryptor.encrypt(target, context(channel)));
                    }
                    if (request.active() && channel.getEncryptedTarget() == null) {
                        throw new RuleViolationException("error.channel.discord-missing");
                    }
                }
                case WHATSAPP -> {
                    // no target yet: the channel can only stay off
                }
            }
            channel.setActive(request.active());
            channels.save(channel);
        }
        return responses(project);
    }

    // Sends a test message through the channel. 400 if the channel is off; DeliveryFailedException (502) if it refuses.
    @Transactional(readOnly = true)
    public void sendTest(UUID ownerId, UUID projectId, ChannelType type) {
        Project project = ownedBy(ownerId, projectId);
        AlertChannel channel = byType(projectId).get(type);
        if (channel == null || !channel.isActive() || !type.available()) {
            throw new RuleViolationException("error.channel.inactive");
        }
        Notice notice = text.test(project.getName(), ownerLocale(project.getOwnerId()), dashboardUrl);
        notifier(type).send(target(channel, project.getOwnerId()), notice);
    }

    // where a channel's target is tied to (Encryptor): its project and type
    private static String context(AlertChannel channel) {
        return Contexts.channel(channel.getProjectId(), channel.getType().name());
    }

    // The real (decrypted) target of a channel; e-mail without a target = the account e-mail
    String target(AlertChannel channel, UUID ownerId) {
        if (channel.getEncryptedTarget() != null) {
            return encryptor.decrypt(channel.getEncryptedTarget(), context(channel));
        }
        return channel.getType() == ChannelType.EMAIL ? accountEmail(ownerId) : null;
    }

    // Alerts are written in the owner's saved language (none saved = English)
    Locale ownerLocale(UUID ownerId) {
        return Languages.of(users.findById(ownerId).map(User::getLocale).orElse(null));
    }

    Notifier notifier(ChannelType type) {
        return notifiers.orderedStream()
                .filter(n -> n.type() == type)
                .findFirst()
                .orElseThrow(() -> new DeliveryFailedException("error.channel.no-notifier", type));
    }

    private List<ChannelResponse> responses(Project project) {
        Map<ChannelType, AlertChannel> saved = byType(project.getId());
        return Arrays.stream(ChannelType.values())
                .map(type -> {
                    AlertChannel channel = saved.get(type);
                    boolean active = channel != null && channel.isActive();
                    return new ChannelResponse(type, active, masked(type, channel, project.getOwnerId()), type.available());
                })
                .toList();
    }

    private String masked(ChannelType type, AlertChannel channel, UUID ownerId) {
        return switch (type) {
            case EMAIL -> channel != null && channel.getEncryptedTarget() != null
                    ? encryptor.decrypt(channel.getEncryptedTarget(), context(channel))
                    : accountEmail(ownerId);
            case DISCORD -> {
                if (channel == null || channel.getEncryptedTarget() == null) {
                    yield null;
                }
                String webhook = encryptor.decrypt(channel.getEncryptedTarget(), context(channel));
                yield "…/" + webhook.substring(Math.max(0, webhook.length() - 6));
            }
            case WHATSAPP -> null;
        };
    }

    private String accountEmail(UUID userId) {
        return users.findById(userId).orElseThrow().getEmail();
    }

    private Map<ChannelType, AlertChannel> byType(UUID projectId) {
        return channels.findAllByProjectId(projectId).stream()
                .collect(Collectors.toMap(AlertChannel::getType, Function.identity()));
    }

    private Project ownedBy(UUID ownerId, UUID projectId) {
        return projects.findByIdAndOwnerId(projectId, ownerId)
                .orElseThrow(() -> new NotFoundException("error.project.not-found"));
    }
}

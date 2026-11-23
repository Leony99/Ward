package com.leonycosta.ward.alert;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.UUID;

// Sends a project's report through every active channel of the project.
// A channel that fails does not stop the others or the check cycle: the error only goes to the log, without the target.
@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final AlertChannelRepository channels;
    private final ChannelService channelService;
    private final AlertText text;
    private final String dashboardUrl;

    public AlertService(AlertChannelRepository channels, ChannelService channelService, AlertText text,
                        @Value("${ward.dashboard-url}") String dashboardUrl) {
        this.channels = channels;
        this.channelService = channelService;
        this.text = text;
        this.dashboardUrl = dashboardUrl;
    }

    public void sendReport(UUID projectId, UUID ownerId, Report report) {
        Notice notice = text.report(report, dashboardUrl);
        for (AlertChannel channel : channels.findAllByProjectId(projectId)) {
            if (!channel.isActive() || !channel.getType().available()) {
                continue;
            }
            try {
                String target = channelService.target(channel, ownerId);
                channelService.notifier(channel.getType()).send(target, notice);
            } catch (RuntimeException e) {
                log.warn("The report of project {} was not sent through {}: {}", projectId, channel.getType(),
                        e.getMessage());
            }
        }
    }

    // The report is written in the owner's language. If it cannot be read (database down), it goes out in English.
    public Locale ownerLocale(UUID ownerId) {
        try {
            return channelService.ownerLocale(ownerId);
        } catch (RuntimeException e) {
            log.warn("Could not read the language of user {}: {}", ownerId, e.getMessage());
            return Locale.ENGLISH;
        }
    }
}

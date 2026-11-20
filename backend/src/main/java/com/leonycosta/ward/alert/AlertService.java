package com.leonycosta.ward.alert;

import com.leonycosta.ward.check.MonitoredComponent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

// Sends an alert (down or recovered) through every active channel of the project.
// A channel that fails does not stop the others or the check cycle: the error only goes to the log, without the target.
@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final AlertChannelRepository channels;
    private final ChannelService channelService;

    public AlertService(AlertChannelRepository channels, ChannelService channelService) {
        this.channels = channels;
        this.channelService = channelService;
    }

    public void send(MonitoredComponent component, AlertType type, Integer httpStatus, String error, Instant at,
                     Duration downFor) {
        AlertMessage message = new AlertMessage(type, component.projectName(), component.componentName(), component.url(),
                httpStatus, error, at, downFor, ownerLocale(component));
        for (AlertChannel channel : channels.findAllByProjectId(component.projectId())) {
            if (!channel.isActive() || !channel.getType().available()) {
                continue;
            }
            try {
                String target = channelService.target(channel, component.ownerId());
                channelService.notifier(channel.getType()).send(target, message);
            } catch (RuntimeException e) {
                log.warn("Alert {} for \"{}\" in project {} was not sent through {}: {}", type, component.componentName(),
                        component.projectId(), channel.getType(), e.getMessage());
            }
        }
    }

    // If the owner's language cannot be read (database down), the alert still goes out, in English
    private Locale ownerLocale(MonitoredComponent component) {
        try {
            return channelService.ownerLocale(component.ownerId());
        } catch (RuntimeException e) {
            log.warn("Could not read the language of the owner of project {}: {}", component.projectId(), e.getMessage());
            return Locale.ENGLISH;
        }
    }
}

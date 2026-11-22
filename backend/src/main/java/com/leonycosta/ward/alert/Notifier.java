package com.leonycosta.ward.alert;

// Sends a notice (a report or the channel test) through a channel. One per channel type (EmailNotifier, DiscordNotifier).
// Throws DeliveryFailedException if the delivery did not work.
public interface Notifier {

    ChannelType type();

    void send(String target, Notice notice);
}

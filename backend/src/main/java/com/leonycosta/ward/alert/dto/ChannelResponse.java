package com.leonycosta.ward.alert.dto;

import com.leonycosta.ward.alert.ChannelType;

// maskedTarget: the whole e-mail; for Discord, only the end ("…/xyz_9"), so the person recognizes which one it is.
// available = false: the channel does not work yet (WhatsApp).
public record ChannelResponse(ChannelType type, boolean active, String maskedTarget, boolean available) {
}

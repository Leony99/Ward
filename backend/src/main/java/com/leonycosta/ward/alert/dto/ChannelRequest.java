package com.leonycosta.ward.alert.dto;

import com.leonycosta.ward.alert.ChannelType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// null target = keep what is saved (the screen never receives the whole webhook, so it cannot send it back).
// For e-mail, an empty target = use the account e-mail.
public record ChannelRequest(@NotNull ChannelType type, boolean active, @Size(max = 500) String target) {
}

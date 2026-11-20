package com.leonycosta.ward.alert;

// How a project sends alerts. WHATSAPP shows up on screen, but cannot be turned on yet (coming soon).
public enum ChannelType {
    EMAIL,
    DISCORD,
    WHATSAPP;

    public boolean available() {
        return this != WHATSAPP;
    }
}

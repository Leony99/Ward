package com.leonycosta.ward.project.dto;

import com.leonycosta.ward.provider.Detail;

import java.util.List;

// A short explanation for the screen to translate: a key (the screen's JSON has the same keys) and its arguments.
public record DetailResponse(String code, List<String> args) {

    public static DetailResponse of(Detail detail) {
        return detail == null ? null : new DetailResponse(detail.code(), detail.args());
    }
}

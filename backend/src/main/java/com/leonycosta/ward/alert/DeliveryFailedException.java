package com.leonycosta.ward.alert;

import com.leonycosta.ward.config.LocalizedException;
import org.springframework.http.HttpStatus;

// The channel refused or did not answer (Resend down, webhook deleted...): 502, the problem is on the other side.
// The message never includes the target, because the Discord webhook is a secret.
public class DeliveryFailedException extends LocalizedException {

    private static final long serialVersionUID = 1L;

    public DeliveryFailedException(String code, Object... args) {
        super(HttpStatus.BAD_GATEWAY, null, code, args);
    }

    public DeliveryFailedException(Throwable cause, String code, Object... args) {
        super(HttpStatus.BAD_GATEWAY, cause, code, args);
    }
}

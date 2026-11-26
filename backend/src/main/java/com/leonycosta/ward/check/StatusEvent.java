package com.leonycosta.ward.check;

import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.ProductStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

// A status change of a product (went down, or came back), or its first status. Only those are recorded: that is
// what lets Ward's database sleep between one outage and the next.
@Entity
@Table(name = "status_event")
@Getter
@NoArgsConstructor
public class StatusEvent {

    private static final int MAX_CODE = 80;
    private static final int MAX_ARGS = 300;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProductStatus status;

    // DOWN: when the outage started. Otherwise: when it was seen.
    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "detail_code")
    private String detailCode;

    // the detail's arguments, one per line
    @Column(name = "detail_args")
    private String detailArgs;

    public StatusEvent(UUID productId, ProductStatus status, Instant occurredAt, Detail detail) {
        this.productId = productId;
        this.status = status;
        this.occurredAt = occurredAt;
        if (detail != null) {
            this.detailCode = cut(detail.code(), MAX_CODE);
            this.detailArgs = cut(String.join("\n", detail.args()), MAX_ARGS);
        }
    }

    public Detail detail() {
        if (detailCode == null) {
            return null;
        }
        List<String> args = detailArgs == null || detailArgs.isEmpty() ? List.of() : Arrays.asList(detailArgs.split("\n"));
        return new Detail(detailCode, args);
    }

    private static String cut(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max);
    }
}

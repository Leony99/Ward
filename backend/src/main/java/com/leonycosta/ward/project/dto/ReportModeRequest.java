package com.leonycosta.ward.project.dto;

import com.leonycosta.ward.project.ReportMode;
import jakarta.validation.constraints.NotNull;

// PUT /api/projects/{id}/report-mode: when the project's report goes out (chosen in the notifications modal).
public record ReportModeRequest(@NotNull ReportMode reportMode) {
}

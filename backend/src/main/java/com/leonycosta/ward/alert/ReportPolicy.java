package com.leonycosta.ward.alert;

import com.leonycosta.ward.project.ReportMode;

// Whether a run's report goes out.
//   - a change (went down / came back) always goes out;
//   - ALWAYS also sends the scheduled runs without a change; right after saving, on the warm-up after a restart and
//     on "check now", only a change goes out (Leony: saving must not send a report by itself; a deploy must not send
//     one per project; clicking "check now" several times must not flood the channels);
//   - CHANGES sends nothing else: a component that stays down is not reported again.
public final class ReportPolicy {

    private ReportPolicy() {
    }

    public static boolean shouldSend(ReportMode mode, RunReason reason, boolean changed) {
        if (changed) {
            return true;
        }
        return mode == ReportMode.ALWAYS && reason == RunReason.SCHEDULED;
    }
}

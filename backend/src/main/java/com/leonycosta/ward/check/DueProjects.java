package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.RunReason;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

// Which projects run on a tick, in this order of precedence:
//   SCHEDULED  one of its slots is in (previousTick, now]
//   SAVED      it was created or edited since the last tick
//   WARMUP     one of its components has no status since Ward started
// The others wait for their next slot.
public final class DueProjects {

    private DueProjects() {
    }

    // hasState: whether a component (by id) already has a status in memory
    public static List<Run> pick(List<MonitoredProject> projects, Instant previousTick, Instant now, Set<UUID> saved,
                                 Predicate<UUID> hasState) {
        List<Run> runs = new ArrayList<>();
        for (MonitoredProject project : projects) {
            Optional<Instant> slot = project.schedule().slotIn(previousTick, now);
            if (slot.isPresent()) {
                runs.add(new Run(project, RunReason.SCHEDULED, slot.get()));
            } else if (saved.contains(project.projectId())) {
                runs.add(new Run(project, RunReason.SAVED, now));
            } else if (project.components().stream().anyMatch(c -> !hasState.test(c.componentId()))) {
                runs.add(new Run(project, RunReason.WARMUP, now));
            }
        }
        return runs;
    }
}

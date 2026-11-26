package com.leonycosta.ward.alert;

import com.leonycosta.ward.check.Change;
import com.leonycosta.ward.provider.Detail;

// A provider of the project that could not be read on this run (WENT_DOWN when it starts, NONE while it lasts), or
// that can be read again (CAME_BACK). error: why it could not be read (null when it came back).
public record UnreachableLine(String provider, Detail error, Change change) {
}

package com.leonycosta.ward.check;

// What one run changed for a product (or a provider that could not be read): went down (UP→DOWN, or first record DOWN), came back (DOWN→UP), or nothing.
// A run with any change is what the CHANGES report mode sends.
public enum Change {
    NONE,
    WENT_DOWN,
    CAME_BACK
}

package com.leonycosta.ward.check;

// What one run changed for a product (or a provider that could not be read). A run with any change is what the
// CHANGES report mode sends.
//   WENT_DOWN  to DOWN (or first record DOWN)       CAME_BACK  from DOWN to UP or WARNING (with the downtime)
//   WARNED     from UP to WARNING                   CLEARED    from WARNING to UP
public enum Change {
    NONE,
    WENT_DOWN,
    CAME_BACK,
    WARNED,
    CLEARED
}

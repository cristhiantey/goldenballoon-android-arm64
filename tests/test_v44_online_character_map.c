#include <stdio.h>
#include "online/online_character_map.h"

int main(void) {
    static const int expected[MDKR_ONLINE_CHARACTER_MAP_COUNT] = {
        CHARACTER_DIDDY, CHARACTER_TIMBER, CHARACTER_PIPSY, CHARACTER_TIPTUP,
        CHARACTER_CONKER, CHARACTER_BUMPER, CHARACTER_BANJO, CHARACTER_KRUNCH,
        CHARACTER_DRUMSTICK, CHARACTER_TT
    };
    for (int online = 0; online < MDKR_ONLINE_CHARACTER_MAP_COUNT; ++online) {
        if (mdkr_online_character_to_engine(online) != expected[online]) {
            fprintf(stderr, "FAIL: online character %d maps to %d, expected %d\n",
                    online, mdkr_online_character_to_engine(online), expected[online]);
            return 1;
        }
        if (mdkr_online_character_from_engine(expected[online]) != online) {
            fprintf(stderr, "FAIL: engine character %d reverse-maps to %d, expected online ID %d\n",
                    expected[online], mdkr_online_character_from_engine(expected[online]), online);
            return 1;
        }
    }
    if (mdkr_online_character_to_engine(-1) != -1 ||
        mdkr_online_character_to_engine(MDKR_ONLINE_CHARACTER_MAP_COUNT) != MDKR_ONLINE_CHARACTER_MAP_COUNT ||
        mdkr_online_character_from_engine(-1) != -1 ||
        mdkr_online_character_from_engine(MDKR_ONLINE_CHARACTER_MAP_COUNT) != MDKR_ONLINE_CHARACTER_MAP_COUNT) {
        fprintf(stderr, "FAIL: invalid online character ID was unexpectedly remapped\n");
        return 1;
    }
    puts("online character map: PASS (10 forward/reverse roster IDs and invalid-ID passthrough)");
    return 0;
}

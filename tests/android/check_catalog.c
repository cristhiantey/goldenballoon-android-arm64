#include "video_config.h"
#include <stdio.h>
#include <string.h>

int main(void) {
    char row[4096];
    int count = 0;
    while (fgets(row, sizeof(row), stdin)) {
        row[strcspn(row, "\r\n")] = 0;
        if (row[0] == '\0') {
            continue;
        }
        char *value = strchr(row, '\t');
        if (!value) {
            fprintf(stderr, "Malformed catalog row %d (missing TAB): %s\n", count + 1, row);
            return 1;
        }
        *value++ = 0;
        if (row[0] == '\0' || value[0] == '\0') {
            fprintf(stderr, "Malformed catalog row %d (empty key/value)\n", count + 1);
            return 1;
        }
        MdkrVideoKey key = mdkr_video_key_from_name(row);
        if (key == MDKR_VIDEO_KEY_COUNT) {
            fprintf(stderr, "Unknown setting: %s\n", row);
            return 1;
        }
        if (strcmp(value, "@schema")) {
            MdkrVideoConfig config;
            mdkr_video_config_defaults(&config);
            if (!mdkr_video_config_set(&config, key, value, MDKR_VIDEO_SOURCE_RUNTIME)) {
                fprintf(stderr, "Invalid catalog value: %s=%s\n", row, value);
                return 1;
            }
        }
        count++;
    }
    if (ferror(stdin)) {
        perror("catalog stdin");
        return 1;
    }
    if (count == 0) {
        fprintf(stderr, "Catalog produced no rows\n");
        return 1;
    }
    printf("Android Spanish catalog: PASS (%d schema/choice checks)\n", count);
    return 0;
}

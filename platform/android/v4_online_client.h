#ifndef GOLDEN_BALLOON_V4_ONLINE_CLIENT_H
#define GOLDEN_BALLOON_V4_ONLINE_CLIENT_H

#include <stdint.h>
#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

#define GB_V4_ONLINE_MAX_ROOMS 12
#define GB_V4_ONLINE_MAX_PLAYERS 6
#define GB_V4_ONLINE_RACE_PLAYERS 4
#define GB_V4_ONLINE_NAME_MAX 24
#define GB_V4_ONLINE_ROOM_NAME_MAX 32
#define GB_V4_ONLINE_HOST_MAX 128
#define GB_V4_ONLINE_MAX_SERVERS 16

typedef enum GbV4OnlineConnectionState {
    GB_V4_ONLINE_DISABLED = 0,
    GB_V4_ONLINE_NO_SERVER,
    GB_V4_ONLINE_CONNECTING,
    GB_V4_ONLINE_CONNECTED,
    GB_V4_ONLINE_ERROR
} GbV4OnlineConnectionState;

typedef struct GbV4OnlineServer {
    char label[32];
    char host[GB_V4_ONLINE_HOST_MAX];
    int ping_ms;          /* median TCP connect RTT-ish sample, -1 pending, -2 unavailable */
    int jitter_ms;        /* max-min across successful samples */
    int loss_pct;         /* failed control-connect samples, 0..100 */
    int smart_score;      /* lower is better; ping + jitter/loss penalties */
    uint8_t state;        /* 0 pending, 1 compatible/online, 2 unavailable */
    uint8_t selected;
} GbV4OnlineServer;

typedef struct GbV4OnlineRoom {
    uint32_t id;
    char name[GB_V4_ONLINE_ROOM_NAME_MAX];
    char host_name[GB_V4_ONLINE_NAME_MAX];
    uint8_t players;
    uint8_t capacity;
    uint16_t track_id;
} GbV4OnlineRoom;

typedef struct GbV4OnlineMember {
    uint64_t id;
    char name[GB_V4_ONLINE_NAME_MAX];
    uint16_t points;
    uint16_t races;
    uint16_t wins;
    uint16_t podiums;
    uint16_t collected;
    uint32_t best_ms;
    uint8_t slot;
    uint8_t character;
    uint8_t vehicle;
    uint8_t is_host;
    char region[4];
    uint8_t selected;
    uint8_t direct;
    int direct_ping_ms;
} GbV4OnlineMember;

typedef struct GbV4OnlineSnapshot {
    GbV4OnlineConnectionState connection;
    int ping_ms;
    uint8_t p2p_mode;
    char region[4];
    char route[48];
    char status[64];
    char player_name[GB_V4_ONLINE_NAME_MAX];
    char server_label[32];
    uint32_t room_id;
    uint64_t self_id;
    uint64_t host_id;
    uint16_t track_id;
    uint32_t match_epoch;
    uint64_t match_seed;
    uint8_t launch_slot_count;
    uint64_t launch_owner[GB_V4_ONLINE_RACE_PLAYERS];
    uint8_t launch_character[GB_V4_ONLINE_RACE_PLAYERS];
    uint8_t launch_vehicle[GB_V4_ONLINE_RACE_PLAYERS];
    uint8_t in_room;
    uint8_t race_started;
    uint8_t room_count;
    uint8_t member_count;
    uint8_t server_count;
    uint8_t selected_server;
    uint8_t smart_match;
    uint8_t bot_count;
    uint8_t show_names;
    GbV4OnlineServer servers[GB_V4_ONLINE_MAX_SERVERS];
    GbV4OnlineRoom rooms[GB_V4_ONLINE_MAX_ROOMS];
    GbV4OnlineMember members[GB_V4_ONLINE_MAX_PLAYERS];
} GbV4OnlineSnapshot;

void gb_v41_p2p_mode(int enabled);
/* Announces the validated ROM identity to online room peers; blank disables matching. */
void gb_v4_online_set_rom_fingerprint(const char *fingerprint);
int gb_v41_p2p_enabled(void);
void gb_v41_region(const char *region);
void gb_v41_selection_ready(int ready);
void gb_v4_online_configure(int enabled, const char *player_name,
                            const char *host, uint16_t port);
void gb_v4_online_shutdown(void);
int gb_v4_online_enabled(void);
int gb_v4_online_local_slot(void);
void gb_v4_online_get_snapshot(GbV4OnlineSnapshot *out);
int gb_v4_online_try_get_snapshot(GbV4OnlineSnapshot *out);
void gb_v4_online_refresh(void);
void gb_v4_online_probe_servers(void);
void gb_v4_online_select_server(uint8_t index);
int gb_v4_online_select_best_server(void);
void gb_v4_online_set_smart_match(int enabled);
void gb_v4_online_create_room(void);
void gb_v4_online_join_room(uint32_t room_id);
/* Joins the native Aemu room mapped from a signaling-service code (4 A-Z0-9 chars). */
int gb_v4_online_request_room_code(const char *code);
int gb_v4_online_private_code_active(void);
void gb_v4_online_set_expected_players(uint8_t count);
uint8_t gb_v4_online_expected_players(void);
void gb_v4_online_leave_room(void);
void gb_v4_online_set_track(uint16_t track_id);
void gb_v4_online_set_character(uint8_t character_id);
void gb_v4_online_set_vehicle(uint8_t vehicle_id);
void gb_v4_online_set_bot_count(uint8_t bot_count);
void gb_v4_online_set_show_names(int enabled);
void gb_v4_online_start_race(void);
void gb_v4_online_end_race(void);
void gb_v4_online_reset_points(void);
void gb_v4_online_send_result(uint8_t placement, uint16_t collected,
                              uint32_t time_ms);
void gb_v4_online_send_input(uint32_t tick, uint16_t buttons, int8_t stick_x,
                             int8_t stick_y);
int gb_v4_online_take_notice(char *out, size_t cap);

#ifdef __cplusplus
}
#endif
#endif

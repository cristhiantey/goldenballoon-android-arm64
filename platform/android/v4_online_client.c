/* Golden Balloon Android V4.0 public online transport.
 *
 * This file implements Golden Balloon's own room/state protocol over the public
 * AemuPostoffice wire protocol used by PPSSPP 1.20+ relay servers.  It is an
 * independent interoperability implementation: it does not embed or copy the
 * GPL aemu_postoffice client implementation.
 *
 * Control / discovery: TCP 27312 (PRO adhocctl v1 wire format)
 * Packet relay:        TCP 27313 (AemuPostoffice PDP wire format)
 * Golden Balloon game code: GBV400001
 */
#include "v4_online_client.h"
#include <string.h>

#if defined(__ANDROID__) || defined(GB_V4_ONLINE_HOST_TEST)

#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <netdb.h>
#include <netinet/tcp.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/select.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <sys/types.h>
#include <time.h>
#include <unistd.h>

#define GBV4_GAME_CODE "GBV400004"
#define GBV4_ADHOCCTL_PORT 27312u
#define GBV4_RELAY_PORT_DELTA 1u
#define GBV4_PDP_PORT 27640u
#define GBV4_CONTROL_RX 8192u
#define GBV4_RELAY_RX 65536u
#define GBV4_WIRE_VERSION 4u
#define GBV4_MAGIC 0x34564247u /* 'GBV4' little-endian */

#define ADHOC_OP_PING 0u
#define ADHOC_OP_LOGIN 1u
#define ADHOC_OP_CONNECT 2u
#define ADHOC_OP_DISCONNECT 3u
#define ADHOC_OP_SCAN 4u
#define ADHOC_OP_SCAN_COMPLETE 5u
#define ADHOC_OP_BSSID 6u
#define ADHOC_OP_CHAT 7u

#define RELAY_INIT_PDP 0

#define GB_WIRE_STATE 1u
#define GB_WIRE_CHARACTER 2u
#define GB_WIRE_START 3u
#define GB_WIRE_RESET 4u
#define GB_WIRE_RESULT 5u
#define GB_WIRE_INPUT 6u
#define GB_WIRE_VEHICLE 7u
#define GB_WIRE_DROP 8u
#define GB_WIRE_INPUT_BATCH 9u
#define GB_WIRE_P2P_OFFER 10u
#define GB_WIRE_ROM_IDENTITY 11u
#include "v41_p2p_udp.h"
#if defined(__ANDROID__)
#include "v41_p2p_upnp.h"
#endif

#define GBV4_INTERNAL_PEERS GB_V4_ONLINE_MAX_PLAYERS

#if defined(__ANDROID__)
/* Implemented by android_bridge.c so the network thread uses the same SDL tick
 * clock as the existing local Wi-Fi/Bluetooth remote-pad path. */
extern void mdkr_android_online_remote_update(int port, int buttons, int x, int y, int active);
extern int mdkr_android_native_match_online_active(void);
extern int mdkr_android_native_match_online_accept(unsigned canonical_slot, uint32_t tick,
                                                    uint16_t buttons, int8_t x, int8_t y);
extern int mdkr_android_native_match_online_drop_propose(unsigned canonical_slot,
                                                         uint32_t *activation_tick);
extern int mdkr_android_native_match_online_drop_apply(unsigned canonical_slot,
                                                       uint32_t activation_tick);
extern void mdkr_android_native_match_online_stop(void);
extern int mdkr_android_native_match_online_next_input(uint32_t *tick, uint16_t *buttons,
                                                       int8_t *x, int8_t *y);
extern void mdkr_android_native_match_online_set_delay(unsigned ticks);
#endif

#pragma pack(push, 1)
typedef struct AdhocLoginPacket {
    uint8_t opcode;
    uint8_t mac[6];
    char nickname[128];
    char game[9];
} AdhocLoginPacket;

typedef struct AdhocConnectPacket {
    uint8_t opcode;
    char group[8];
} AdhocConnectPacket;

typedef struct AdhocScanPacket {
    uint8_t opcode;
    char group[8];
    uint8_t leader_mac[6];
} AdhocScanPacket;

typedef struct AdhocConnectEvent {
    uint8_t opcode;
    char nickname[128];
    uint8_t mac[6];
    uint32_t id;
} AdhocConnectEvent;

typedef struct AdhocDisconnectEvent {
    uint8_t opcode;
    uint32_t id;
} AdhocDisconnectEvent;

typedef struct AdhocBssidEvent {
    uint8_t opcode;
    uint8_t mac[6];
} AdhocBssidEvent;

typedef struct RelayInitPacket {
    int32_t init_type;
    uint8_t src_addr[8];
    uint16_t sport;
    uint8_t dst_addr[8];
    uint16_t dport;
} RelayInitPacket;

typedef struct RelayPdpHeader {
    uint8_t addr[8];
    uint16_t port;
    uint32_t size;
} RelayPdpHeader;

typedef struct GbWireHeader {
    uint32_t magic;
    uint8_t version;
    uint8_t type;
    uint16_t size;
    uint32_t seq;
} GbWireHeader;

typedef struct GbWireState {
    GbWireHeader h;
    uint16_t track_id;
    uint8_t race_started;
    uint8_t bot_count;
    uint8_t show_names;
    uint8_t reserved[3];
} GbWireState;

typedef struct GbWireCharacter {
    GbWireHeader h;
    uint8_t character;
} GbWireCharacter;

typedef struct GbWireVehicle {
    GbWireHeader h;
    uint8_t vehicle;
} GbWireVehicle;

typedef struct GbWireStart {
    GbWireHeader h;
    uint32_t match_epoch;
    uint64_t match_seed;
    uint16_t track_id;
    uint8_t slot_count;
    uint8_t bot_count;
    uint8_t show_names;
    uint8_t reserved;
    uint64_t owners[GB_V4_ONLINE_RACE_PLAYERS];
    uint8_t characters[GB_V4_ONLINE_RACE_PLAYERS];
    uint8_t vehicles[GB_V4_ONLINE_RACE_PLAYERS];
} GbWireStart;

typedef struct GbWireResult {
    GbWireHeader h;
    uint8_t placement;
    uint8_t reserved;
    uint16_t collected;
    uint32_t time_ms;
} GbWireResult;

typedef struct GbWireInput {
    GbWireHeader h;
    uint32_t tick;
    uint16_t buttons;
    int8_t stick_x;
    int8_t stick_y;
} GbWireInput;

#define GBV4_INPUT_BATCH_MAX 12u
typedef struct GbWireInputSample {
    uint32_t tick;
    uint16_t buttons;
    int8_t stick_x;
    int8_t stick_y;
} GbWireInputSample;
typedef struct GbWireInputBatch {
    GbWireHeader h;
    uint8_t count;
    uint8_t reserved[3];
    GbWireInputSample samples[GBV4_INPUT_BATCH_MAX];
} GbWireInputBatch;

typedef struct GbWireDrop {
    GbWireHeader h;
    uint32_t activation_tick;
    uint8_t canonical_slot;
    uint8_t reserved[3];
} GbWireDrop;
#pragma pack(pop)

typedef struct PublicServerPreset {
    const char *label;
    const char *host;
    const char *region;
} PublicServerPreset;

/* Public AemuPostoffice relays from PPSSPP's maintained server list.
 * Direct measurement on the player's phone is authoritative: labels/regions
 * are hints only, never a hardcoded assumption about which route is fastest. */
static const PublicServerPreset kPublicServers[] = {
    { "BR RELAY SP", "jpa36a7.glddns.com", "BR" },
    { "PSP BRASIL SP", "pspbrasil.duckdns.org", "BR" },
    { "BR SPRAWL", "brazil-01.sprawl-relay.link", "BR" },
    { "NT ARENA BR", "ntarena.duckdns.org", "BR" },
    { "ARENA US", "relay-usa.arenaanywhere.site", "US" },
    { "PSI-HATE US", "psi-hate.com", "US" },
    { "MGN US", "psp.mgn.pub", "US" },
    { "SOCOM FR", "socom.cc", "EU" },
    { "EA HUB FR", "eahub.eu", "EU" },
    { "ARENA EU", "relay.arenaanywhere.site", "EU" },
    { "GAMES NEXUS IT", "adhoc.gamesnexus.ovh", "EU" },
    { "AEMU TEST DE", "185.183.157.234", "EU" },
    { "ARENA SA", "relay-sa.arenaanywhere.site", "SA" },
    { "JEDDAH RELAY", "jeddah-relay.ddns.net", "MENA" },
    { "ARENA ASIA", "relay-asia.arenaanywhere.site", "ASIA" },
    { "NEKO PSP JP", "cat.wjg.jp", "JP" },
    { "ALPHA ADHOC IN", "140.245.237.12", "IN" },
};

typedef struct InternalRoom {
    uint32_t id;
    char group[9];
    uint8_t leader_mac[6];
} InternalRoom;

typedef struct InternalPeer {
    uint8_t used;
    uint8_t mac[6];
    uint32_t server_id;
    char name[GB_V4_ONLINE_NAME_MAX];
    uint8_t character;
    uint8_t vehicle;
    uint16_t points;
    uint16_t races;
    uint16_t wins;
    uint16_t podiums;
    uint16_t collected;
    uint32_t best_ms;
    int remote_port;
    int race_slot;
    uint64_t last_rx_ms;
    uint8_t race_dropped;
    char region[4];
    uint8_t selected;
    uint8_t reported_selected;
    uint8_t rom_mismatch;
    char rom_fingerprint[80];
} InternalPeer;

static pthread_mutex_t s_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_t s_thread;
static int s_thread_started;
static pthread_t s_probe_thread;
static _Atomic int s_probe_running;
static _Atomic int s_stop;
static _Atomic int s_force_reconnect;
static int s_enabled;
static char s_name[GB_V4_ONLINE_NAME_MAX] = "Player";
static char s_config_host[GB_V4_ONLINE_HOST_MAX];
static uint16_t s_control_port = GBV4_ADHOCCTL_PORT;
static GbV4OnlineSnapshot s_snapshot;
static InternalRoom s_rooms[GB_V4_ONLINE_MAX_ROOMS];
static InternalPeer s_peers[GBV4_INTERNAL_PEERS];
static uint8_t s_self_mac[6];
static uint8_t s_host_mac[6];
static char s_group[9];
static uint32_t s_wire_seq;
static uint64_t s_last_state_tx;
static int s_control_fd = -1;
static int s_relay_fd = -1;
static char s_active_host[GB_V4_ONLINE_HOST_MAX];
static uint16_t s_active_control_port;
static int s_smart_match = 1;
static uint8_t s_local_character;
static uint8_t s_local_vehicle;
static char s_notice[96];
static _Atomic int s_p2p_mode;
static GbP2pState s_p2p={.fd=-1};
static char s_region[4]="??";
static uint8_t s_selection_ready;
static uint64_t s_p2p_offer_tx;
static uint64_t s_last_rom_identity_tx;
static char s_rom_fingerprint[80];
#if defined(__ANDROID__)
static _Atomic int s_upnp_worker_running;
typedef struct GbP2pUpnpJob { int fd; uint32_t room; uint32_t local_ip; uint16_t local_port; } GbP2pUpnpJob;
static void *p2p_upnp_worker(void *opaque) {
    GbP2pUpnpJob *job=(GbP2pUpnpJob*)opaque;
    uint16_t external_port=0;
    int ok=gb_p2p_upnp_map_udp(job->local_ip,job->local_port,&external_port);
    if(ok) {
        pthread_mutex_lock(&s_lock);
        if(atomic_load(&s_p2p_mode) && s_snapshot.in_room && s_snapshot.room_id==job->room &&
           s_p2p.fd==job->fd && s_p2p.offer.local_port==job->local_port) {
            s_p2p.offer.public_port=external_port; s_p2p.upnp_mapped=1;
        }
        pthread_mutex_unlock(&s_lock);
    }
    free(job); atomic_store(&s_upnp_worker_running,0); return NULL;
}
static void p2p_try_upnp_async(int fd,uint32_t room,uint32_t local_ip,uint16_t local_port) {
    if(fd<0||!local_ip||!local_port||atomic_exchange(&s_upnp_worker_running,1))return;
    GbP2pUpnpJob *job=(GbP2pUpnpJob*)calloc(1,sizeof(*job));
    if(!job){atomic_store(&s_upnp_worker_running,0);return;}
    job->fd=fd;job->room=room;job->local_ip=local_ip;job->local_port=local_port;
    pthread_t thread;
    if(pthread_create(&thread,NULL,p2p_upnp_worker,job)!=0){free(job);atomic_store(&s_upnp_worker_running,0);return;}
    pthread_detach(thread);
}
#endif
typedef struct GbWireP2pOffer { GbWireHeader h; GbP2pOffer offer; } GbWireP2pOffer;
/* Optional additive capability packet. Older clients safely ignore type 11. */
typedef struct GbWireRomIdentity { GbWireHeader h; char fingerprint[80]; } GbWireRomIdentity;

typedef enum GbV4PendingAction {
    GBV4_ACTION_NONE = 0,
    GBV4_ACTION_SCAN,
    GBV4_ACTION_CREATE,
    GBV4_ACTION_JOIN,
    GBV4_ACTION_JOIN_CODE,
    GBV4_ACTION_LEAVE
} GbV4PendingAction;

static GbV4PendingAction s_pending_action = GBV4_ACTION_NONE;
static uint32_t s_pending_room_id;
static char s_pending_group[9];
static _Atomic int s_private_code_active;
static _Atomic int s_expected_players = 2;

static GbWireHeader make_wire_header(uint8_t type, uint16_t size);
static void relay_broadcast_locked(const void *payload, size_t len);

static uint64_t monotonic_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t)ts.tv_sec * 1000u + (uint64_t)ts.tv_nsec / 1000000u;
}

static void clean_field(char *out, size_t cap, const char *in) {
    size_t used = 0u;
    if (cap == 0u) return;
    if (in == NULL) in = "";
    while (*in != '\0' && used + 1u < cap) {
        unsigned char c = (unsigned char)*in++;
        if (c < 32u || c == '\t' || c == '\n' || c == '\r') continue;
        out[used++] = (char)c;
    }
    out[used] = '\0';
}

static uint32_t fnv1a32(const void *data, size_t len) {
    const uint8_t *p = (const uint8_t *)data;
    uint32_t h = 2166136261u;
    while (len--) { h ^= *p++; h *= 16777619u; }
    return h;
}

static uint64_t id_from_mac(const uint8_t mac[6]) {
    uint64_t v = 0u;
    for (int i = 0; i < 6; i++) v = (v << 8u) | mac[i];
    return v ? v : 1u;
}

static int mac_equal(const uint8_t a[6], const uint8_t b[6]) {
    return memcmp(a, b, 6u) == 0;
}

static void make_self_mac(void) {
    uint32_t a = fnv1a32(s_name, strlen(s_name));
    uint64_t t = monotonic_ms() ^ (uint64_t)getpid();
    uint32_t b = fnv1a32(&t, sizeof(t));
    s_self_mac[0] = 0x02u; /* locally administered, unicast */
    s_self_mac[1] = (uint8_t)(a >> 24);
    s_self_mac[2] = (uint8_t)(a >> 16);
    s_self_mac[3] = (uint8_t)(a >> 8);
    s_self_mac[4] = (uint8_t)b;
    s_self_mac[5] = (uint8_t)(b >> 8);
    if ((s_self_mac[1] | s_self_mac[2] | s_self_mac[3] | s_self_mac[4] | s_self_mac[5]) == 0u)
        s_self_mac[5] = 1u;
}

static int set_nonblock(int fd) {
    int flags = fcntl(fd, F_GETFL, 0);
    return flags >= 0 && fcntl(fd, F_SETFL, flags | O_NONBLOCK) == 0;
}

static int connect_tcp(const char *host, uint16_t port, int timeout_ms, int keep_nonblock) {
    struct addrinfo hints, *list = NULL, *it;
    char port_text[16];
    int fd = -1;
    memset(&hints, 0, sizeof(hints));
    hints.ai_family = AF_UNSPEC;
    hints.ai_socktype = SOCK_STREAM;
    snprintf(port_text, sizeof(port_text), "%u", (unsigned)port);
    if (getaddrinfo(host, port_text, &hints, &list) != 0) return -1;
    for (it = list; it; it = it->ai_next) {
        fd_set wfds;
        struct timeval tv;
        int err = 0;
        socklen_t errlen = sizeof(err);
        fd = socket(it->ai_family, it->ai_socktype, it->ai_protocol);
        if (fd < 0) continue;
        set_nonblock(fd);
        if (connect(fd, it->ai_addr, it->ai_addrlen) == 0) {
            if (!keep_nonblock) fcntl(fd, F_SETFL, fcntl(fd, F_GETFL, 0) & ~O_NONBLOCK);
            break;
        }
        if (errno != EINPROGRESS) { close(fd); fd = -1; continue; }
        FD_ZERO(&wfds); FD_SET(fd, &wfds);
        tv.tv_sec = timeout_ms / 1000;
        tv.tv_usec = (timeout_ms % 1000) * 1000;
        if (select(fd + 1, NULL, &wfds, NULL, &tv) <= 0 ||
            getsockopt(fd, SOL_SOCKET, SO_ERROR, &err, &errlen) != 0 || err != 0) {
            close(fd); fd = -1; continue;
        }
        if (!keep_nonblock) fcntl(fd, F_SETFL, fcntl(fd, F_GETFL, 0) & ~O_NONBLOCK);
        break;
    }
    freeaddrinfo(list);
    if (fd >= 0) {
        int one = 1;
        (void)setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, &one, sizeof(one));
    }
    return fd;
}

static void seed_server_snapshot_locked(void) {
    unsigned count = (unsigned)(sizeof(kPublicServers) / sizeof(kPublicServers[0]));
    if (count > GB_V4_ONLINE_MAX_SERVERS) count = GB_V4_ONLINE_MAX_SERVERS;
    s_snapshot.server_count = (uint8_t)count;
    s_snapshot.selected_server = 255u;
    s_snapshot.smart_match = (uint8_t)(s_smart_match != 0);
    for (unsigned i = 0; i < count; i++) {
        GbV4OnlineServer *dst = &s_snapshot.servers[i];
        if (dst->host[0] == '\0') {
            snprintf(dst->label, sizeof(dst->label), "%s", kPublicServers[i].label);
            snprintf(dst->host, sizeof(dst->host), "%s", kPublicServers[i].host);
            dst->ping_ms = -1;
            dst->jitter_ms = -1;
            dst->loss_pct = 0;
            dst->smart_score = 999999;
            dst->state = 0u;
        }
        dst->selected = (uint8_t)(strcmp(s_config_host, kPublicServers[i].host) == 0);
        if (dst->selected) s_snapshot.selected_server = (uint8_t)i;
    }
}

static int compare_ints(const void *aa, const void *bb) {
    int a = *(const int *)aa, b = *(const int *)bb;
    return (a > b) - (a < b);
}

typedef struct ProbeJob { unsigned index; } ProbeJob;

static void *probe_server_worker(void *arg) {
    ProbeJob *job=(ProbeJob *)arg;
    const unsigned i=job->index;
    const unsigned samples_per_server=2u;
    int samples[2]={-1,-1};
    unsigned successes=0u;
    int min_ping=0x7fffffff,max_ping=0;
    int relay_ok=0;

    /* First compatible result is published immediately.  The second sample is
     * only a refinement for jitter/loss, so the server list becomes usable as
     * soon as the phone completes one control + relay handshake. */
    for(unsigned sample=0; sample<samples_per_server && !atomic_load(&s_stop); sample++) {
        uint64_t t0=monotonic_ms();
        int control=connect_tcp(kPublicServers[i].host,GBV4_ADHOCCTL_PORT,300,0);
        if(control>=0) {
            uint64_t elapsed=monotonic_ms()-t0;
            close(control);
            if(elapsed>9999u)elapsed=9999u;
            samples[successes++]=(int)elapsed;
            if((int)elapsed<min_ping)min_ping=(int)elapsed;
            if((int)elapsed>max_ping)max_ping=(int)elapsed;
            if(!relay_ok) {
                int relay=connect_tcp(kPublicServers[i].host,
                    (uint16_t)(GBV4_ADHOCCTL_PORT+GBV4_RELAY_PORT_DELTA),300,0);
                relay_ok=relay>=0;
                if(relay>=0)close(relay);
            }
            if(relay_ok) {
                int ping=min_ping;
                int jitter=successes>1u?max_ping-min_ping:0;
                int loss=(int)(((sample+1u-successes)*100u)/(sample+1u));
                pthread_mutex_lock(&s_lock);
                seed_server_snapshot_locked();
                s_snapshot.servers[i].ping_ms=ping;
                s_snapshot.servers[i].jitter_ms=jitter;
                s_snapshot.servers[i].loss_pct=loss;
                s_snapshot.servers[i].smart_score=ping+(jitter*2)+(loss*4);
                s_snapshot.servers[i].state=1u;
                pthread_mutex_unlock(&s_lock);
            }
        }
        if(sample+1u<samples_per_server)usleep(8000);
    }

    int ping=-2,jitter=9999,loss=100,score=999999;
    uint8_t state=2u;
    if(successes>0u && relay_ok) {
        qsort(samples,successes,sizeof(samples[0]),compare_ints);
        ping=samples[0];
        jitter=max_ping-min_ping;
        loss=(int)(((samples_per_server-successes)*100u)/samples_per_server);
        score=ping+(jitter*2)+(loss*4);
        state=1u;
    }
    pthread_mutex_lock(&s_lock);
    seed_server_snapshot_locked();
    s_snapshot.servers[i].ping_ms=ping;
    s_snapshot.servers[i].jitter_ms=jitter;
    s_snapshot.servers[i].loss_pct=loss;
    s_snapshot.servers[i].smart_score=score;
    s_snapshot.servers[i].state=state;
    pthread_mutex_unlock(&s_lock);
    return NULL;
}

static void *probe_thread_main(void *unused) {
    (void)unused;
    unsigned count=(unsigned)(sizeof(kPublicServers)/sizeof(kPublicServers[0]));
    if(count>GB_V4_ONLINE_MAX_SERVERS)count=GB_V4_ONLINE_MAX_SERVERS;
    pthread_t workers[GB_V4_ONLINE_MAX_SERVERS];
    ProbeJob jobs[GB_V4_ONLINE_MAX_SERVERS];
    uint8_t started[GB_V4_ONLINE_MAX_SERVERS]={0};
    /* Probe all regions concurrently. Worst-case UI wait is now roughly one
     * server timeout window instead of N servers multiplied by that window. */
    for(unsigned i=0;i<count && !atomic_load(&s_stop);i++) {
        jobs[i].index=i;
        if(pthread_create(&workers[i],NULL,probe_server_worker,&jobs[i])==0)started[i]=1u;
        else (void)probe_server_worker(&jobs[i]);
    }
    for(unsigned i=0;i<count;i++)if(started[i])pthread_join(workers[i],NULL);
    atomic_store(&s_probe_running,0);
    return NULL;
}

static int send_all(int fd, const void *data, size_t len) {
    const uint8_t *p = (const uint8_t *)data;
    while (len) {
        ssize_t n = send(fd, p, len, MSG_NOSIGNAL);
        if (n < 0 && errno == EINTR) continue;
        if (n < 0 && (errno == EAGAIN || errno == EWOULDBLOCK)) {
            fd_set wfds; struct timeval tv = {0, 200000};
            FD_ZERO(&wfds); FD_SET(fd, &wfds);
            if (select(fd + 1, NULL, &wfds, NULL, &tv) > 0) continue;
        }
        if (n <= 0) return 0;
        p += (size_t)n; len -= (size_t)n;
    }
    return 1;
}

static void snapshot_status_locked(GbV4OnlineConnectionState st, const char *text) {
    s_snapshot.connection = st;
    clean_field(s_snapshot.status, sizeof(s_snapshot.status), text);
}

static void set_notice_locked(const char *text) {
    clean_field(s_notice, sizeof(s_notice), text);
}

static void clear_room_state_locked(void) {
#if defined(__ANDROID__)
    for (int port = 0; port < GB_V4_ONLINE_RACE_PLAYERS; port++) mdkr_android_online_remote_update(port, 0, 0, 0, 0);
#endif
    gb_p2p_close(&s_p2p);
    s_selection_ready=0;
    s_p2p_offer_tx=0;
    s_last_rom_identity_tx=0;
    memset(s_peers, 0, sizeof(s_peers));
    memset(s_host_mac, 0, sizeof(s_host_mac));
    s_group[0] = '\0';
    s_snapshot.in_room = 0u;
    s_snapshot.room_id = 0u;
    s_snapshot.host_id = 0u;
    s_snapshot.member_count = 0u;
    s_snapshot.race_started = 0u;
    s_snapshot.match_epoch = 0u;
    s_snapshot.match_seed = 0u;
    s_snapshot.launch_slot_count = 0u;
    memset(s_snapshot.launch_owner, 0, sizeof(s_snapshot.launch_owner));
    memset(s_snapshot.launch_character, 0, sizeof(s_snapshot.launch_character));
    memset(s_snapshot.launch_vehicle, 0, sizeof(s_snapshot.launch_vehicle));
#if defined(__ANDROID__)
    if (mdkr_android_native_match_online_active()) mdkr_android_native_match_online_stop();
#endif
}

static int mac_is_zero(const uint8_t mac[6]) {
    static const uint8_t zero[6] = {0};
    return memcmp(mac, zero, sizeof(zero)) == 0;
}

static int peer_index_by_mac(const uint8_t mac[6]) {
    for (int i = 0; i < GBV4_INTERNAL_PEERS; i++) if (s_peers[i].used && mac_equal(s_peers[i].mac, mac)) return i;
    return -1;
}

static int peer_index_by_server_id(uint32_t id) {
    for (int i = 0; i < GBV4_INTERNAL_PEERS; i++) if (s_peers[i].used && s_peers[i].server_id == id) return i;
    return -1;
}

static int normalize_rom_fingerprint(const char *input, char output[80]) {
    if (!input || !output) return 0;
    size_t n = strlen(input);
    size_t prefix = 0u;
    if (n == 71u && strncmp(input, "us.v80:", 7u) == 0) prefix = 7u;
    else if (n == 72u && strncmp(input, "pal.v80:", 8u) == 0) prefix = 8u;
    else return 0;
    for (size_t i = prefix; i < n; ++i) {
        unsigned char c = (unsigned char)input[i];
        if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) return 0;
        output[i] = (char)((c >= 'A' && c <= 'F') ? c + ('a' - 'A') : c);
    }
    memcpy(output, input, prefix);
    output[n] = '\0';
    return 1;
}

static InternalPeer *ensure_peer_locked(const uint8_t mac[6], const char *name, uint32_t server_id) {
    int idx = peer_index_by_mac(mac);
    if (idx < 0) {
        for (int i = 0; i < GBV4_INTERNAL_PEERS; i++) if (!s_peers[i].used) { idx = i; break; }
    }
    if (idx < 0) return NULL;
    InternalPeer *p = &s_peers[idx];
    if (!p->used) {
        memset(p, 0, sizeof(*p));
        p->used = 1u;
        memcpy(p->mac, mac, 6u);
        p->remote_port = -1;
        p->race_slot = -1;
    }
    p->server_id = server_id;
    p->last_rx_ms = monotonic_ms();
    if (name && name[0]) clean_field(p->name, sizeof(p->name), name);
    return p;
}

static int peer_cmp(const void *aa, const void *bb) {
    const InternalPeer *a = *(InternalPeer * const *)aa;
    const InternalPeer *b = *(InternalPeer * const *)bb;
    const int ah = mac_equal(a->mac, s_host_mac);
    const int bh = mac_equal(b->mac, s_host_mac);
    if (ah != bh) return bh - ah;
    return memcmp(a->mac, b->mac, 6u);
}

static void rebuild_members_locked(void) {
    InternalPeer *order[GBV4_INTERNAL_PEERS];
    int count = 0;
    for (int i = 0; i < GBV4_INTERNAL_PEERS; i++) {
        s_peers[i].remote_port = -1;
        if (s_peers[i].used) order[count++] = &s_peers[i];
    }
    qsort(order, (size_t)count, sizeof(order[0]), peer_cmp);
    s_snapshot.member_count = (uint8_t)count;
    s_snapshot.self_id = id_from_mac(s_self_mac);
    s_snapshot.host_id = mac_is_zero(s_host_mac) ? 0u : id_from_mac(s_host_mac);
    for (int i = 0; i < count; i++) {
        InternalPeer *p = order[i];
        GbV4OnlineMember *m = &s_snapshot.members[i];
        memset(m, 0, sizeof(*m));
        m->id = id_from_mac(p->mac);
        m->slot = (uint8_t)i;
        snprintf(m->region,sizeof(m->region),"%s",p->region[0]?p->region:"??");
        m->selected=p->selected;
        GbP2pPeer *direct=gb_p2p_peer(&s_p2p,p->mac,0);
        m->direct=(uint8_t)gb_p2p_direct(direct,monotonic_ms());
        m->direct_ping_ms=m->direct?direct->rtt:-1;
        clean_field(m->name, sizeof(m->name), p->name[0] ? p->name : "Player");
        m->points = p->points; m->races = p->races; m->wins = p->wins;
        m->podiums = p->podiums; m->collected = p->collected; m->best_ms = p->best_ms;
        m->character = p->character;
        m->vehicle = p->vehicle;
        m->is_host = mac_equal(p->mac, s_host_mac) ? 1u : 0u;
        /* Canonical race slot is the remote input port.  This keeps host-first
         * racer ordering identical on every phone; the Android input layer
         * remaps this phone's physical controller into its own canonical slot. */
        if (!mac_equal(p->mac, s_self_mac) && i < GB_V4_ONLINE_RACE_PLAYERS) p->remote_port = i;
    }
}

static InternalPeer *peer_by_endpoint_id_locked(uint64_t id) {
    for (int i = 0; i < GBV4_INTERNAL_PEERS; i++) {
        if (s_peers[i].used && id_from_mac(s_peers[i].mac) == id) return &s_peers[i];
    }
    return NULL;
}

static void freeze_race_slots_locked(void) {
    for (int i = 0; i < GBV4_INTERNAL_PEERS; i++) {
        if (s_peers[i].used) s_peers[i].race_slot = -1;
    }
    for (unsigned slot = 0; slot < s_snapshot.launch_slot_count &&
         slot < GB_V4_ONLINE_RACE_PLAYERS; slot++) {
        InternalPeer *peer = peer_by_endpoint_id_locked(s_snapshot.launch_owner[slot]);
        if (peer) peer->race_slot = (int)slot;
    }
}

#if defined(__ANDROID__)
static void broadcast_drop_locked(unsigned slot, uint32_t activation_tick) {
    GbWireDrop m;
    memset(&m, 0, sizeof(m));
    m.h = make_wire_header(GB_WIRE_DROP, (uint16_t)sizeof(m));
    m.activation_tick = activation_tick;
    m.canonical_slot = (uint8_t)slot;
    relay_broadcast_locked(&m, sizeof(m));
}
#endif

static int schedule_drop_locked(InternalPeer *peer, const char *reason) {
#if defined(__ANDROID__)
    if (!peer || peer->race_slot < 0 || peer->race_slot >= GB_V4_ONLINE_RACE_PLAYERS ||
        peer->race_dropped || !s_snapshot.race_started ||
        !mdkr_android_native_match_online_active()) return 0;
    if (s_snapshot.self_id != s_snapshot.host_id) return 0;
    uint32_t activation_tick = 0u;
    if (!mdkr_android_native_match_online_drop_propose((unsigned)peer->race_slot,
                                                       &activation_tick)) return 0;
    peer->race_dropped = 1u;
    broadcast_drop_locked((unsigned)peer->race_slot, activation_tick);
    char notice[96];
    snprintf(notice, sizeof(notice), "%s se desconecto. La carrera continua con CPU.",
             peer->name[0] ? peer->name : "Un jugador");
    set_notice_locked(notice);
    snprintf(s_snapshot.status, sizeof(s_snapshot.status), "%s", reason ? reason : "Jugador desconectado");
    return 1;
#else
    (void)peer; (void)reason;
    return 0;
#endif
}

static void elect_host_locked(void) {
    const uint8_t *best = NULL;
    for (int i = 0; i < GBV4_INTERNAL_PEERS; i++) {
        if (!s_peers[i].used) continue;
        if (best == NULL || memcmp(s_peers[i].mac, best, 6u) < 0) best = s_peers[i].mac;
    }
    if (best != NULL) memcpy(s_host_mac, best, 6u);
    else memset(s_host_mac, 0, 6u);
}

static void add_self_locked(void) {
    InternalPeer *self = ensure_peer_locked(s_self_mac, s_name, 0u);
    if (self) {
        snprintf(self->region,sizeof(self->region),"%s",s_region);
        self->reported_selected=s_selection_ready;
        self->selected=s_selection_ready;
        snprintf(self->rom_fingerprint,sizeof(self->rom_fingerprint),"%s",s_rom_fingerprint);
        self->character = s_local_character % 13u;
        self->vehicle = s_local_vehicle % 3u;
    }
    rebuild_members_locked();
}

static void room_from_scan_locked(const AdhocScanPacket *sp) {
    uint32_t id = fnv1a32(sp->group, sizeof(sp->group));
    for (unsigned i = 0; i < s_snapshot.room_count; i++) if (s_rooms[i].id == id) return;
    if (s_snapshot.room_count >= GB_V4_ONLINE_MAX_ROOMS) return;
    unsigned i = s_snapshot.room_count++;
    InternalRoom *ir = &s_rooms[i];
    GbV4OnlineRoom *r = &s_snapshot.rooms[i];
    memset(ir, 0, sizeof(*ir)); memset(r, 0, sizeof(*r));
    ir->id = id; memcpy(ir->group, sp->group, 8u); ir->group[8] = '\0'; memcpy(ir->leader_mac, sp->leader_mac, 6u);
    r->id = id;
    snprintf(r->name, sizeof(r->name), "SALA %.8s", ir->group);
    snprintf(r->host_name, sizeof(r->host_name), "PUBLICA");
    r->players = 0u; r->capacity = GB_V4_ONLINE_MAX_PLAYERS; r->track_id = 0u;
}

static int control_send_scan(int fd) { uint8_t op = ADHOC_OP_SCAN; return send_all(fd, &op, 1u); }
static int control_send_ping(int fd) { uint8_t op = ADHOC_OP_PING; return send_all(fd, &op, 1u); }
static int control_send_disconnect(int fd) { uint8_t op = ADHOC_OP_DISCONNECT; return send_all(fd, &op, 1u); }

static int control_send_connect(int fd, const char group[9]) {
    AdhocConnectPacket p; memset(&p, 0, sizeof(p)); p.opcode = ADHOC_OP_CONNECT; memcpy(p.group, group, 8u);
    return send_all(fd, &p, sizeof(p));
}

static int control_login(int fd) {
    AdhocLoginPacket p; memset(&p, 0, sizeof(p)); p.opcode = ADHOC_OP_LOGIN;
    memcpy(p.mac, s_self_mac, 6u); strncpy(p.nickname, s_name, sizeof(p.nickname)-1u); memcpy(p.game, atomic_load(&s_p2p_mode)?"GBV410P2P":GBV4_GAME_CODE, 9u);
    return send_all(fd, &p, sizeof(p));
}

static size_t control_packet_size(uint8_t op) {
    switch (op) {
        case ADHOC_OP_SCAN: return sizeof(AdhocScanPacket);
        case ADHOC_OP_SCAN_COMPLETE: return 1u;
        case ADHOC_OP_CONNECT: return sizeof(AdhocConnectEvent);
        case ADHOC_OP_BSSID: return sizeof(AdhocBssidEvent);
        case ADHOC_OP_DISCONNECT: return sizeof(AdhocDisconnectEvent);
        case ADHOC_OP_CHAT: return 193u; /* opcode + 64-byte message + 128-byte nickname */
        default: return 0u;
    }
}

static void handle_control_packet(const uint8_t *packet, size_t len) {
    pthread_mutex_lock(&s_lock);
    switch (packet[0]) {
        case ADHOC_OP_SCAN:
            if (len == sizeof(AdhocScanPacket) && !s_snapshot.in_room) room_from_scan_locked((const AdhocScanPacket *)packet);
            break;
        case ADHOC_OP_SCAN_COMPLETE:
            if (!s_snapshot.in_room) snprintf(s_snapshot.status, sizeof(s_snapshot.status), "Salas actualizadas");
            break;
        case ADHOC_OP_BSSID:
            if (len == sizeof(AdhocBssidEvent)) {
                const AdhocBssidEvent *e = (const AdhocBssidEvent *)packet;
                memcpy(s_host_mac, e->mac, 6u);
                s_snapshot.in_room = 1u;
                s_snapshot.room_id = fnv1a32(s_group, 8u);
                add_self_locked();
                snprintf(s_snapshot.status, sizeof(s_snapshot.status), "En sala");
            }
            break;
        case ADHOC_OP_CONNECT:
            if (len == sizeof(AdhocConnectEvent)) {
                const AdhocConnectEvent *e = (const AdhocConnectEvent *)packet;
                char nick[129]; memcpy(nick, e->nickname, 128u); nick[128] = '\0';
                ensure_peer_locked(e->mac, nick, e->id);
                add_self_locked();
            }
            break;
        case ADHOC_OP_DISCONNECT:
            if (len == sizeof(AdhocDisconnectEvent)) {
                const AdhocDisconnectEvent *e = (const AdhocDisconnectEvent *)packet;
                int idx = peer_index_by_server_id(e->id);
                if (idx >= 0 && !mac_equal(s_peers[idx].mac, s_self_mac)) {
                    InternalPeer departed = s_peers[idx];
                    const int was_host = mac_equal(s_host_mac, departed.mac);
#if defined(__ANDROID__)
                    if (departed.remote_port >= 0 && departed.remote_port < GB_V4_ONLINE_RACE_PLAYERS)
                        mdkr_android_online_remote_update(departed.remote_port, 0, 0, 0, 0);
#endif
                    memset(&s_peers[idx], 0, sizeof(s_peers[idx]));
                    if (was_host) elect_host_locked();
                    rebuild_members_locked();
                    if (s_snapshot.race_started && departed.race_slot >= 0 && !departed.race_dropped) {
                        InternalPeer temp = departed;
                        (void)schedule_drop_locked(&temp, was_host ? "Host desconectado; host migrado" : "Jugador desconectado");
                    }
                    char notice[96];
                    snprintf(notice, sizeof(notice), "%s se desconecto. Puedes seguir o salir normalmente.",
                             departed.name[0] ? departed.name : "Un jugador");
                    set_notice_locked(notice);
                    if (was_host && !s_snapshot.race_started)
                        snprintf(s_snapshot.status, sizeof(s_snapshot.status), "Host migrado");
                }
            }
            break;
        default: break;
    }
    pthread_mutex_unlock(&s_lock);
}

static int open_relay(const char *host, uint16_t control_port) {
    uint16_t relay_port = (uint16_t)(control_port + GBV4_RELAY_PORT_DELTA);
    int fd = connect_tcp(host, relay_port, 1800, 1);
    if (fd < 0) return -1;
    RelayInitPacket init; memset(&init, 0, sizeof(init));
    init.init_type = RELAY_INIT_PDP; memcpy(init.src_addr, s_self_mac, 6u); init.sport = GBV4_PDP_PORT;
    if (!send_all(fd, &init, sizeof(init))) { close(fd); return -1; }
    return fd;
}

static int relay_send_to(int fd, const uint8_t mac[6], const void *payload, size_t len) {
    RelayPdpHeader h;
    if (fd < 0 || len > 10u * 1024u) return 0;
    memset(&h, 0, sizeof(h)); memcpy(h.addr, mac, 6u); h.port = GBV4_PDP_PORT; h.size = (uint32_t)len;
    return send_all(fd, &h, sizeof(h)) && send_all(fd, payload, len);
}

#define GB_P2P_RELAY_REPAIR_EVERY 12u
static void relay_broadcast_locked(const void *payload, size_t len) {
    if (!s_snapshot.in_room) return;
    const GbWireHeader *h = len >= sizeof(GbWireHeader) ? (const GbWireHeader *)payload : NULL;
    const int input_packet = h && (h->type == GB_WIRE_INPUT || h->type == GB_WIRE_INPUT_BATCH);
    const int direct_first = atomic_load(&s_p2p_mode) && input_packet && s_p2p.fd >= 0;
    const uint64_t now = direct_first ? monotonic_ms() : 0u;
    for (int i = 0; i < GBV4_INTERNAL_PEERS; i++) {
        if (!s_peers[i].used || mac_equal(s_peers[i].mac, s_self_mac)) continue;
        int sent_direct = 0;
        int send_repair = 1;
        if (direct_first) {
            GbP2pPeer *route = gb_p2p_peer(&s_p2p, s_peers[i].mac, 0);
            sent_direct = gb_p2p_send(&s_p2p, s_peers[i].mac, payload, len, now);
            if (sent_direct && route) {
                route->direct_tx_count++;
                /* Don't stream every input twice over the WAN relay. Send a
                 * sparse repair copy so transient UDP loss can be corrected;
                 * if direct probing expires, every packet falls back to relay. */
                send_repair = (route->direct_tx_count % GB_P2P_RELAY_REPAIR_EVERY) == 0u;
            }
        }
        if ((!sent_direct || send_repair) && s_relay_fd >= 0)
            relay_send_to(s_relay_fd, s_peers[i].mac, payload, len);
    }
}

static GbWireHeader make_wire_header(uint8_t type, uint16_t size) {
    GbWireHeader h; h.magic = GBV4_MAGIC; h.version = GBV4_WIRE_VERSION; h.type = type; h.size = size; h.seq = ++s_wire_seq; return h;
}

static void broadcast_state_locked(void) {
    /* START carries the frozen deterministic launch descriptor. Re-send it
     * before the lightweight state heartbeat while racing so a relay reconnect
     * cannot leave a peer with race_started but no epoch/seed/seat mapping. */
    if (s_snapshot.race_started && s_snapshot.match_epoch != 0u &&
        s_snapshot.launch_slot_count >= 2u) {
        GbWireStart start; memset(&start,0,sizeof(start));
        start.h=make_wire_header(GB_WIRE_START,(uint16_t)sizeof(start));
        start.match_epoch=s_snapshot.match_epoch;
        start.match_seed=s_snapshot.match_seed;
        start.track_id=s_snapshot.track_id;
        start.slot_count=s_snapshot.launch_slot_count; start.bot_count=s_snapshot.bot_count; start.show_names=s_snapshot.show_names;
        memcpy(start.owners,s_snapshot.launch_owner,sizeof(start.owners));
        memcpy(start.characters,s_snapshot.launch_character,sizeof(start.characters));
        memcpy(start.vehicles,s_snapshot.launch_vehicle,sizeof(start.vehicles));
        relay_broadcast_locked(&start,sizeof(start));
    }
    GbWireState m; memset(&m, 0, sizeof(m)); m.h = make_wire_header(GB_WIRE_STATE, (uint16_t)sizeof(m));
    m.track_id = s_snapshot.track_id; m.race_started = s_snapshot.race_started;
    m.bot_count=s_snapshot.bot_count; m.show_names=s_snapshot.show_names;
    relay_broadcast_locked(&m, sizeof(m)); s_last_state_tx = monotonic_ms();
}

static void apply_result_locked(InternalPeer *p, const GbWireResult *m) {
    static const uint16_t score[GB_V4_ONLINE_MAX_PLAYERS] = {10,8,6,4,2,1};
    if (!p) return;
    p->races++;
    if (m->placement < GB_V4_ONLINE_MAX_PLAYERS) p->points = (uint16_t)(p->points + score[m->placement]);
    if (m->placement == 0u) p->wins++;
    if (m->placement < 3u) p->podiums++;
    p->collected = (uint16_t)(p->collected + m->collected);
    if (m->time_ms && (!p->best_ms || m->time_ms < p->best_ms)) p->best_ms = m->time_ms;
}

static void handle_wire(const uint8_t src_mac[6], const uint8_t *payload, size_t len) {
    if (len < sizeof(GbWireHeader)) return;
    const GbWireHeader *h = (const GbWireHeader *)payload;
    if (h->magic != GBV4_MAGIC || h->version != GBV4_WIRE_VERSION || h->size != len) return;
    pthread_mutex_lock(&s_lock);
    int idx = peer_index_by_mac(src_mac);
    InternalPeer *peer = idx >= 0 ? &s_peers[idx] : NULL;
    if (peer) peer->last_rx_ms = monotonic_ms();
    switch (h->type) {
        case GB_WIRE_P2P_OFFER:
            if(atomic_load(&s_p2p_mode)&&peer&&len==sizeof(GbWireP2pOffer)) {
                const GbP2pOffer *o=&((const GbWireP2pOffer*)payload)->offer;
                memcpy(peer->region,o->region,3);peer->region[3]=0;
                peer->reported_selected=o->selected?1:0;
                peer->selected=(peer->reported_selected && !peer->rom_mismatch)?1:0;
                if(s_p2p.fd>=0)gb_p2p_offer(&s_p2p,src_mac,o);
                rebuild_members_locked();
            }
            break;
        case GB_WIRE_ROM_IDENTITY:
            if (peer && len == sizeof(GbWireRomIdentity)) {
                char incoming[80];
                char normalized[80];
                memcpy(incoming, ((const GbWireRomIdentity *)payload)->fingerprint, sizeof(incoming));
                incoming[sizeof(incoming) - 1u] = '\0';
                if (!normalize_rom_fingerprint(incoming, normalized)) {
                    peer->rom_mismatch = 1u;
                    peer->selected = 0u;
                    set_notice_locked("Un jugador anuncio una huella de ROM invalida.");
                } else {
                    snprintf(peer->rom_fingerprint, sizeof(peer->rom_fingerprint), "%s", normalized);
                    if (s_rom_fingerprint[0] && strcmp(s_rom_fingerprint, normalized) != 0) {
                        peer->rom_mismatch = 1u;
                        peer->selected = 0u;
                        set_notice_locked("ROM diferente: la carrera queda bloqueada hasta corregirla.");
                    } else {
                        peer->rom_mismatch = 0u;
                        peer->selected = peer->reported_selected ? 1u : 0u;
                    }
                }
            }
            break;
        case GB_WIRE_STATE:
            if (len == sizeof(GbWireState) && mac_equal(src_mac, s_host_mac)) {
                const GbWireState *m = (const GbWireState *)payload;
                s_snapshot.track_id = m->track_id; s_snapshot.race_started = m->race_started; s_snapshot.bot_count=m->bot_count; s_snapshot.show_names=m->show_names;
            }
            break;
        case GB_WIRE_CHARACTER:
            if (len == sizeof(GbWireCharacter) && peer) peer->character = ((const GbWireCharacter *)payload)->character % 13u;
            break;
        case GB_WIRE_VEHICLE:
            if (len == sizeof(GbWireVehicle) && peer) peer->vehicle = ((const GbWireVehicle *)payload)->vehicle % 3u;
            break;
        case GB_WIRE_START:
            if (len == sizeof(GbWireStart) && mac_equal(src_mac, s_host_mac)) {
                const GbWireStart *m = (const GbWireStart *)payload;
                if (m->match_epoch != 0u && m->slot_count >= 2u &&
                    m->slot_count <= GB_V4_ONLINE_RACE_PLAYERS) {
                    if (s_snapshot.match_epoch != m->match_epoch) {
                        uint64_t start_now=monotonic_ms();
                        for (int i=0;i<GBV4_INTERNAL_PEERS;i++) if (s_peers[i].used) {
                            s_peers[i].race_dropped=0u;
                            s_peers[i].last_rx_ms=start_now;
                        }
                    }
                    s_snapshot.match_epoch = m->match_epoch;
                    s_snapshot.match_seed = m->match_seed;
                    s_snapshot.track_id = m->track_id;
                    s_snapshot.launch_slot_count = m->slot_count;
                    s_snapshot.bot_count = m->bot_count;
                    s_snapshot.show_names = m->show_names;
                    memcpy(s_snapshot.launch_owner, m->owners, sizeof(m->owners));
                    memcpy(s_snapshot.launch_character, m->characters, sizeof(m->characters));
                    memcpy(s_snapshot.launch_vehicle, m->vehicles, sizeof(m->vehicles));
                    s_snapshot.race_started = 1u;
                    freeze_race_slots_locked();
                }
            }
            break;
        case GB_WIRE_RESET:
            if (mac_equal(src_mac, s_host_mac)) for (int i=0;i<GBV4_INTERNAL_PEERS;i++) if (s_peers[i].used) {
                s_peers[i].points=s_peers[i].races=s_peers[i].wins=s_peers[i].podiums=s_peers[i].collected=0u; s_peers[i].best_ms=0u;
            }
            break;
        case GB_WIRE_RESULT:
            if (len == sizeof(GbWireResult) && peer) apply_result_locked(peer, (const GbWireResult *)payload);
            break;
        case GB_WIRE_INPUT:
            if (len == sizeof(GbWireInput) && peer) {
                const GbWireInput *m = (const GbWireInput *)payload;
                const int canonical = peer->race_slot >= 0 ? peer->race_slot : peer->remote_port;
#if defined(__ANDROID__)
                if (canonical >= 0 && canonical < GB_V4_ONLINE_RACE_PLAYERS) {
                    if (mdkr_android_native_match_online_active())
                        (void)mdkr_android_native_match_online_accept((unsigned)canonical, m->tick, m->buttons, m->stick_x, m->stick_y);
                    else
                        mdkr_android_online_remote_update(canonical, m->buttons, m->stick_x, m->stick_y, 1);
                }
#else
                (void)m; (void)canonical;
#endif
            }
            break;
        case GB_WIRE_INPUT_BATCH:
            if (len == sizeof(GbWireInputBatch) && peer) {
                const GbWireInputBatch *m = (const GbWireInputBatch *)payload;
                const int canonical = peer->race_slot >= 0 ? peer->race_slot : peer->remote_port;
                unsigned count = m->count > GBV4_INPUT_BATCH_MAX ? GBV4_INPUT_BATCH_MAX : m->count;
#if defined(__ANDROID__)
                if (canonical >= 0 && canonical < GB_V4_ONLINE_RACE_PLAYERS) {
                    for (unsigned k=0;k<count;k++) {
                        const GbWireInputSample *sample=&m->samples[k];
                        if (mdkr_android_native_match_online_active())
                            (void)mdkr_android_native_match_online_accept((unsigned)canonical, sample->tick, sample->buttons, sample->stick_x, sample->stick_y);
                        else if (k+1u==count)
                            mdkr_android_online_remote_update(canonical, sample->buttons, sample->stick_x, sample->stick_y, 1);
                    }
                }
#else
                (void)m; (void)canonical; (void)count;
#endif
            }
            break;
        case GB_WIRE_DROP:
            if (len == sizeof(GbWireDrop) && mac_equal(src_mac, s_host_mac)) {
                const GbWireDrop *m = (const GbWireDrop *)payload;
#if defined(__ANDROID__)
                if (m->canonical_slot < GB_V4_ONLINE_RACE_PLAYERS && mdkr_android_native_match_online_active())
                    (void)mdkr_android_native_match_online_drop_apply(m->canonical_slot, m->activation_tick);
#endif
                for (int i=0;i<GBV4_INTERNAL_PEERS;i++) {
                    if (s_peers[i].used && s_peers[i].race_slot == (int)m->canonical_slot) {
                        s_peers[i].race_dropped = 1u;
                        char notice[96];
                        snprintf(notice, sizeof(notice), "%s perdio conexion. La carrera continua con CPU.",
                                 s_peers[i].name[0] ? s_peers[i].name : "Un jugador");
                        set_notice_locked(notice);
                        break;
                    }
                }
            }
            break;
        default: break;
    }
    rebuild_members_locked();
    pthread_mutex_unlock(&s_lock);
}

static int relay_pump(uint8_t *buf, size_t *used) {
    ssize_t n;
    if (s_relay_fd < 0) return 1;
    n = recv(s_relay_fd, buf + *used, GBV4_RELAY_RX - *used, 0);
    if (n == 0) return 0;
    if (n < 0) {
        if (errno == EAGAIN || errno == EWOULDBLOCK || errno == EINTR) return 1;
        return 0;
    }
    *used += (size_t)n;
    while (*used >= sizeof(RelayPdpHeader)) {
        RelayPdpHeader h; memcpy(&h, buf, sizeof(h));
        if (h.size > 10u * 1024u) return 0;
        if (*used < sizeof(h) + h.size) break;
        handle_wire(h.addr, buf + sizeof(h), h.size);
        memmove(buf, buf + sizeof(h) + h.size, *used - sizeof(h) - h.size);
        *used -= sizeof(h) + h.size;
    }
    return 1;
}

static void make_group_name(char out[9]) {
    static const char hex[] = "0123456789ABCDEF";
    uint32_t x = fnv1a32(s_self_mac, 6u) ^ (uint32_t)monotonic_ms();
    int written = 0;
    out[0]='G'; out[1]='B';
    for (size_t i = 0; s_name[i] != '\0' && written < 2; i++) {
        unsigned char ch = (unsigned char)s_name[i];
        if (ch >= 'a' && ch <= 'z') ch = (unsigned char)(ch - ('a' - 'A'));
        if ((ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9')) out[2 + written++] = (char)ch;
    }
    while (written < 2) out[2 + written++] = 'X';
    for (int i=0;i<4;i++) { out[4+i] = hex[(x >> ((3-i)*4)) & 15u]; }
    out[8]='\0';
}

static void request_join_group(const char group[9]) {
    pthread_mutex_lock(&s_lock); memcpy(s_group, group, 9u); clear_room_state_locked(); memcpy(s_group, group, 9u); add_self_locked(); pthread_mutex_unlock(&s_lock);
    if (s_control_fd >= 0) control_send_connect(s_control_fd, group);
}

static void process_api_requests(void) {
    GbV4PendingAction action;
    uint32_t room_id;
    char explicit_group[9] = {0};

    pthread_mutex_lock(&s_lock);
    action = s_pending_action;
    room_id = s_pending_room_id;
    memcpy(explicit_group, s_pending_group, sizeof(explicit_group));
    s_pending_group[0] = '\0';
    s_pending_action = GBV4_ACTION_NONE;
    s_pending_room_id = 0u;
    pthread_mutex_unlock(&s_lock);

    switch (action) {
        case GBV4_ACTION_SCAN:
            pthread_mutex_lock(&s_lock);
            s_snapshot.room_count = 0u;
            memset(s_rooms, 0, sizeof(s_rooms));
            pthread_mutex_unlock(&s_lock);
            if (s_control_fd >= 0) {
                control_send_scan(s_control_fd);
            }
            break;
        case GBV4_ACTION_CREATE: {
            char group[9];
            make_group_name(group);
            request_join_group(group);
            break;
        }
        case GBV4_ACTION_JOIN: {
            char group[9] = {0};
            pthread_mutex_lock(&s_lock);
            for (unsigned i = 0; i < s_snapshot.room_count; i++) {
                if (s_rooms[i].id == room_id) {
                    memcpy(group, s_rooms[i].group, sizeof(group));
                    break;
                }
            }
            pthread_mutex_unlock(&s_lock);
            if (group[0] != '\0') {
                request_join_group(group);
            }
            break;
        }
        case GBV4_ACTION_JOIN_CODE:
            if (explicit_group[0] != '\0') request_join_group(explicit_group);
            break;
        case GBV4_ACTION_LEAVE:
            if (s_control_fd >= 0) {
                control_send_disconnect(s_control_fd);
            }
            pthread_mutex_lock(&s_lock);
            clear_room_state_locked();
            pthread_mutex_unlock(&s_lock);
            break;
        case GBV4_ACTION_NONE:
        default:
            break;
    }
}

static int select_server(char *host, size_t cap, char *label, size_t label_cap, unsigned attempt) {
    char configured[GB_V4_ONLINE_HOST_MAX];
    int auto_mode;
    int best = -1;
    int best_score = 0x7fffffff;
    pthread_mutex_lock(&s_lock);
    snprintf(configured, sizeof(configured), "%s", s_config_host);
    seed_server_snapshot_locked();
    auto_mode = configured[0] == '\0' || strcmp(configured,"AUTO") == 0 || strcmp(configured,"auto") == 0;
    if (auto_mode) {
        for (unsigned i = 0; i < s_snapshot.server_count; i++) {
            if (s_snapshot.servers[i].state == 1u && s_snapshot.servers[i].ping_ms >= 0 &&
                s_snapshot.servers[i].smart_score < best_score) {
                best_score = s_snapshot.servers[i].smart_score;
                best = (int)i;
            }
        }
    }
    pthread_mutex_unlock(&s_lock);
    if (!auto_mode) {
        snprintf(host, cap, "%s", configured);
        snprintf(label, label_cap, "SELECCIONADO");
        return 1;
    }
    unsigned count=(unsigned)(sizeof(kPublicServers)/sizeof(kPublicServers[0]));
    unsigned idx = best >= 0 ? (unsigned)best : (attempt % count);
    snprintf(host,cap,"%s",kPublicServers[idx].host);
    snprintf(label,label_cap,"%s",kPublicServers[idx].label);
    return 1;
}

static void host_check_peer_liveness_locked(uint64_t now) {
    /* V4.0 final: ordinary WAN silence is NOT treated as a disconnect.
     * AemuPostoffice's explicit ADHOC_OP_DISCONNECT event is authoritative.
     * This avoids converting temporary jitter, GC/scheduler stalls or relay
     * congestion into a false CPU takeover while Internet is still present. */
    (void)now;
}

static int native_match_active_for_io(void) {
#if defined(__ANDROID__)
    return mdkr_android_native_match_online_active();
#else
    return 0;
#endif
}

static void flush_native_match_inputs(void) {
#if defined(__ANDROID__)
    if (!native_match_active_for_io()) return;
    GbWireInputBatch batch; memset(&batch,0,sizeof(batch));
    for (unsigned n=0; n<GBV4_INPUT_BATCH_MAX; n++) {
        uint32_t tick; uint16_t buttons; int8_t x,y;
        if (!mdkr_android_native_match_online_next_input(&tick,&buttons,&x,&y)) break;
        GbWireInputSample *sample=&batch.samples[batch.count++];
        sample->tick=tick; sample->buttons=buttons; sample->stick_x=x; sample->stick_y=y;
    }
    if(batch.count) {
        batch.h=make_wire_header(GB_WIRE_INPUT_BATCH,(uint16_t)sizeof(batch));
        pthread_mutex_lock(&s_lock);
        if(s_snapshot.in_room) relay_broadcast_locked(&batch,sizeof(batch));
        pthread_mutex_unlock(&s_lock);
    }
#endif
}

/* Socket setup/DNS is on the network worker, outside the snapshot lock. */
static void p2p_pump(void) {
    static uint64_t last_attempt;
    uint8_t mac[6];uint32_t room;int start;
    uint64_t now=monotonic_ms();
    pthread_mutex_lock(&s_lock);
    start=atomic_load(&s_p2p_mode)&&s_snapshot.in_room&&s_p2p.fd<0&&now-last_attempt>5000;
    memcpy(mac,s_self_mac,6);room=s_snapshot.room_id;
    pthread_mutex_unlock(&s_lock);
    if(start){GbP2pState next;memset(&next,0,sizeof(next));next.fd=-1;last_attempt=now;
        int initialized=gb_p2p_init(&next,mac), installed=0;
        pthread_mutex_lock(&s_lock);
        if(initialized&&atomic_load(&s_p2p_mode)&&s_snapshot.in_room&&s_snapshot.room_id==room&&s_p2p.fd<0){
            s_p2p=next;installed=1;
        } else if(initialized) gb_p2p_close(&next);
        pthread_mutex_unlock(&s_lock);
#if defined(__ANDROID__)
        if(installed)p2p_try_upnp_async(next.fd,room,next.offer.local_ip,next.offer.local_port);
#else
        (void)installed;
#endif
    }
    pthread_mutex_lock(&s_lock);
    if(!atomic_load(&s_p2p_mode)||!s_snapshot.in_room){pthread_mutex_unlock(&s_lock);return;}
    gb_p2p_tick(&s_p2p,now);
    if(now-s_p2p_offer_tx>=1000&&s_relay_fd>=0){
        GbWireP2pOffer offer={0};offer.h=make_wire_header(GB_WIRE_P2P_OFFER,sizeof(offer));offer.offer=s_p2p.offer;
        memcpy(offer.offer.region,s_region,sizeof(s_region));offer.offer.selected=s_selection_ready;
        relay_broadcast_locked(&offer,sizeof(offer));s_p2p_offer_tx=now;add_self_locked();
    }
    /* ROM identities are compatibility metadata, not game data. They go over
     * the existing lobby/control relay, never into latency-sensitive UDP input. */
    if(s_rom_fingerprint[0] && now-s_last_rom_identity_tx>=1000u && s_relay_fd>=0 && s_snapshot.member_count>1u){
        GbWireRomIdentity identity={0};
        identity.h=make_wire_header(GB_WIRE_ROM_IDENTITY,(uint16_t)sizeof(identity));
        snprintf(identity.fingerprint,sizeof(identity.fingerprint),"%s",s_rom_fingerprint);
        relay_broadcast_locked(&identity,sizeof(identity));
        s_last_rom_identity_tx=now;
    }
    int direct=0,peers=0;
    for(unsigned i=0;i<s_snapshot.member_count;i++)if(s_snapshot.members[i].id!=s_snapshot.self_id){peers++;direct+=s_snapshot.members[i].direct!=0;}
    snprintf(s_snapshot.route,sizeof(s_snapshot.route),direct?"UDP DIRECTO %d/%d · RELAY DE RESCATE":"NEGOCIANDO UDP DIRECTO · RELAY DE RESCATE",direct,peers);
    pthread_mutex_unlock(&s_lock);
    for(int i=0;i<32;i++){
        uint8_t source[6],payload[GB_P2P_MAX_PAYLOAD];size_t length=0;
        pthread_mutex_lock(&s_lock);
        int result=s_p2p.fd>=0?gb_p2p_receive(&s_p2p,now,source,payload,&length):-1;
        pthread_mutex_unlock(&s_lock);
        if(result<0)break;
        if(result>0&&length>=sizeof(GbWireHeader)){
            GbWireHeader h;memcpy(&h,payload,sizeof(h));
            if(h.type==GB_WIRE_INPUT||h.type==GB_WIRE_INPUT_BATCH)handle_wire(source,payload,length);
        }
    }
}

static void *client_thread(void *unused) {
    (void)unused;
    unsigned attempt = 0u;
    uint8_t control_buf[GBV4_CONTROL_RX]; size_t control_used = 0u;
    uint8_t relay_buf[GBV4_RELAY_RX]; size_t relay_used = 0u;
    uint64_t next_ping = 0u, next_scan = 0u;
    uint64_t room_reconnect_deadline = 0u;
    char room_reconnect_group[9] = {0};
    char room_reconnect_host[GB_V4_ONLINE_HOST_MAX] = {0};
    uint16_t room_reconnect_port = 0u;
    int room_reconnect_pending = 0;
    while (!atomic_load(&s_stop)) {
        if (atomic_exchange(&s_force_reconnect, 0)) goto reconnect;
        int enabled; uint16_t port; char host[GB_V4_ONLINE_HOST_MAX], label[32];
        pthread_mutex_lock(&s_lock); enabled = s_enabled; port = s_control_port; pthread_mutex_unlock(&s_lock);
        if (!enabled) { pthread_mutex_lock(&s_lock); snapshot_status_locked(GB_V4_ONLINE_DISABLED,"Online desactivado"); pthread_mutex_unlock(&s_lock); usleep(200000); continue; }
        if (s_control_fd < 0) {
            /* Direct race packets must not be paced by the Aemu control socket.
             * Keep the negotiated UDP path pumping during its 30s reconnect grace;
             * lobby discovery still resumes once the control socket reconnects. */
            p2p_pump();
            flush_native_match_inputs();
            uint64_t t0 = monotonic_ms();
            int preserve_direct_race = 0;
            if (room_reconnect_pending && t0 >= room_reconnect_deadline) {
                pthread_mutex_lock(&s_lock);
                /* Once the race is frozen, do not kill a healthy direct UDP data
                 * plane only because the lobby/control relay is down. Keep it alive
                 * while every remote peer still has a recent direct ACK. */
                if(s_snapshot.in_room && s_snapshot.race_started && s_p2p.fd>=0) {
                    unsigned peers=0, direct_peers=0;
                    for(int i=0;i<GBV4_INTERNAL_PEERS;i++)if(s_peers[i].used&&!mac_equal(s_peers[i].mac,s_self_mac)) {
                        peers++;
                        if(gb_p2p_direct(gb_p2p_peer(&s_p2p,s_peers[i].mac,0),t0))direct_peers++;
                    }
                    preserve_direct_race=peers>0u&&peers==direct_peers;
                }
                if(preserve_direct_race) {
                    room_reconnect_deadline=t0+30000u;
                    set_notice_locked("La carrera sigue por UDP directo mientras se recupera el servicio de sala.");
                } else {
                    set_notice_locked("Se perdio la conexion a Internet. Saliendo de la sesion online de forma segura.");
                    clear_room_state_locked();
                    room_reconnect_pending = 0;
                    room_reconnect_group[0] = '\0';
                }
                snapshot_status_locked(GB_V4_ONLINE_CONNECTING, preserve_direct_race ? "Carrera activa por UDP directo; recuperando control..." : "Conexion perdida; reconectando...");
                pthread_mutex_unlock(&s_lock);
            }
            if (room_reconnect_pending) {
                snprintf(host,sizeof(host),"%s",room_reconnect_host);
                snprintf(label,sizeof(label),"%s",s_snapshot.server_label[0] ? s_snapshot.server_label : "RELAY");
                port = room_reconnect_port;
            } else {
                select_server(host,sizeof(host),label,sizeof(label),attempt++);
            }
            pthread_mutex_lock(&s_lock);
            snapshot_status_locked(GB_V4_ONLINE_CONNECTING, preserve_direct_race ? "Carrera activa por UDP directo; recuperando control..." : (room_reconnect_pending ? "Reconectando sin cerrar la carrera..." : "Buscando servicio de sala..."));
            snprintf(s_snapshot.server_label,sizeof(s_snapshot.server_label),"%s",label);
            pthread_mutex_unlock(&s_lock);
            s_control_fd = connect_tcp(host, port, room_reconnect_pending ? 900 : 1800, 1);
            if (s_control_fd < 0 || !control_login(s_control_fd)) {
                if (s_control_fd >= 0) close(s_control_fd);
                s_control_fd = -1;
                pthread_mutex_lock(&s_lock);
                snapshot_status_locked(GB_V4_ONLINE_CONNECTING, room_reconnect_pending ? "Reintentando la misma sala..." : "Servicio de sala no disponible; probando otro");
                pthread_mutex_unlock(&s_lock);
                usleep(room_reconnect_pending ? 180000 : 500000);
                continue;
            }
            snprintf(s_active_host,sizeof(s_active_host),"%s",host); s_active_control_port=port;
            pthread_mutex_lock(&s_lock); s_snapshot.connection=GB_V4_ONLINE_CONNECTED; s_snapshot.ping_ms=(int)(monotonic_ms()-t0); snprintf(s_snapshot.status,sizeof(s_snapshot.status), room_reconnect_pending ? "Reconectado" : "Conectado");
#if defined(__ANDROID__)
            /* Local control must feel like V3.2 Local: never delay the player's
             * own input on purpose. Remote peers absorb WAN latency through
             * repeat-last prediction + rollback/correction. */
            mdkr_android_native_match_online_set_delay(0u);
#endif
            pthread_mutex_unlock(&s_lock);
            control_used = relay_used = 0u; next_ping = 0u; next_scan = 0u;
            if (room_reconnect_pending && room_reconnect_group[0]) {
                control_send_connect(s_control_fd, room_reconnect_group);
                room_reconnect_pending = 0;
                room_reconnect_group[0] = '\0';
            } else {
                control_send_scan(s_control_fd);
            }
        }
        process_api_requests();
        p2p_pump();
        flush_native_match_inputs();
        if (s_relay_fd < 0) {
            pthread_mutex_lock(&s_lock); int in_room = s_group[0] != '\0'; pthread_mutex_unlock(&s_lock);
            if (in_room) s_relay_fd = open_relay(s_active_host, s_active_control_port);
        }
        uint64_t now = monotonic_ms();
        if (now >= next_ping) { if(!control_send_ping(s_control_fd)) goto reconnect; next_ping=now+3000u; }
        pthread_mutex_lock(&s_lock);
        int in_room = s_snapshot.in_room;
        int is_host = in_room && s_snapshot.self_id == s_snapshot.host_id;
        if (is_host) host_check_peer_liveness_locked(now);
        pthread_mutex_unlock(&s_lock);
        if (!in_room && now >= next_scan) { control_send_scan(s_control_fd); next_scan=now+3000u; }
        if (is_host && s_relay_fd >= 0 && now - s_last_state_tx >= 1000u) { pthread_mutex_lock(&s_lock); broadcast_state_locked(); pthread_mutex_unlock(&s_lock); }

        fd_set rfds; struct timeval tv={0, native_match_active_for_io() ? 2000 : 50000}; int maxfd=s_control_fd;
        FD_ZERO(&rfds); FD_SET(s_control_fd,&rfds); if(s_relay_fd>=0){FD_SET(s_relay_fd,&rfds); if(s_relay_fd>maxfd)maxfd=s_relay_fd;}
        int sel=select(maxfd+1,&rfds,NULL,NULL,&tv);
        if(sel<0 && errno!=EINTR) goto reconnect;
        if(sel>0 && FD_ISSET(s_control_fd,&rfds)) {
            ssize_t n = recv(s_control_fd, control_buf + control_used, sizeof(control_buf) - control_used, 0);
            if (n <= 0) {
                goto reconnect;
            }
            control_used += (size_t)n;
            while(control_used>0u){ size_t ps=control_packet_size(control_buf[0]); if(ps==0u){goto reconnect;} if(control_used<ps)break; handle_control_packet(control_buf,ps); memmove(control_buf,control_buf+ps,control_used-ps); control_used-=ps; }
            if(control_used==sizeof(control_buf)) goto reconnect;
        }
        if(sel>0 && s_relay_fd>=0 && FD_ISSET(s_relay_fd,&rfds)) if(!relay_pump(relay_buf,&relay_used)){close(s_relay_fd);s_relay_fd=-1;relay_used=0u;}
        flush_native_match_inputs();
        continue;
reconnect:
        if (s_control_fd >= 0) {
            close(s_control_fd);
        }
        if (s_relay_fd >= 0) {
            close(s_relay_fd);
        }
        s_control_fd = -1;
        s_relay_fd = -1;
        control_used = 0u;
        relay_used = 0u;
        pthread_mutex_lock(&s_lock);
        if (s_snapshot.in_room && s_group[0]) {
            /* A socket reset is not the same thing as losing Internet. Preserve
             * the room, frozen race slots and native simulation while the same
             * relay is retried for a grace window. */
            if (!room_reconnect_pending) {
                room_reconnect_pending = 1;
                room_reconnect_deadline = monotonic_ms() + 30000u;
                memcpy(room_reconnect_group, s_group, sizeof(room_reconnect_group));
                snprintf(room_reconnect_host,sizeof(room_reconnect_host),"%s",s_active_host);
                room_reconnect_port = s_active_control_port;
            }
            snapshot_status_locked(GB_V4_ONLINE_CONNECTING, "Reconectando sin cerrar la carrera...");
        } else {
            clear_room_state_locked();
            snapshot_status_locked(GB_V4_ONLINE_CONNECTING, "Reconectando...");
        }
        pthread_mutex_unlock(&s_lock);
        usleep(room_reconnect_pending ? 180000 : 400000);
    }
    if (s_control_fd >= 0) {
        close(s_control_fd);
    }
    if (s_relay_fd >= 0) {
        close(s_relay_fd);
    }
    s_control_fd = -1;
    s_relay_fd = -1;
    return NULL;
}

int gb_v4_online_take_notice(char *out, size_t cap) {
    if (out == NULL || cap == 0u) return 0;
    pthread_mutex_lock(&s_lock);
    int has = s_notice[0] != '\0';
    if (has) {
        snprintf(out, cap, "%s", s_notice);
        s_notice[0] = '\0';
    } else out[0] = '\0';
    pthread_mutex_unlock(&s_lock);
    return has;
}

void gb_v4_online_set_rom_fingerprint(const char *fingerprint) {
    char normalized[80] = {0};
    if (fingerprint && fingerprint[0] && !normalize_rom_fingerprint(fingerprint, normalized)) {
        normalized[0] = '\0';
    }
    pthread_mutex_lock(&s_lock);
    snprintf(s_rom_fingerprint, sizeof(s_rom_fingerprint), "%s", normalized);
    int self_idx = peer_index_by_mac(s_self_mac);
    if (s_snapshot.in_room && self_idx >= 0) {
        snprintf(s_peers[self_idx].rom_fingerprint, sizeof(s_peers[self_idx].rom_fingerprint), "%s", s_rom_fingerprint);
    }
    s_last_rom_identity_tx = 0u;
    pthread_mutex_unlock(&s_lock);
}

void gb_v41_p2p_mode(int enabled){
    pthread_mutex_lock(&s_lock);
    if(atomic_load(&s_p2p_mode)!=(enabled!=0)){
        atomic_store(&s_p2p_mode,enabled!=0);clear_room_state_locked();
        s_snapshot.p2p_mode=(uint8_t)(enabled!=0);atomic_store(&s_force_reconnect,1);
    }
    pthread_mutex_unlock(&s_lock);
}
int gb_v41_p2p_enabled(void){return atomic_load(&s_p2p_mode);}
void gb_v41_region(const char *region){
    pthread_mutex_lock(&s_lock);
    snprintf(s_region,sizeof(s_region),"%.3s",region&&*region?region:"??");
    for(unsigned i=0;s_region[i];i++)if(s_region[i]>='a'&&s_region[i]<='z')s_region[i]-=32;
    memcpy(s_snapshot.region,s_region,sizeof(s_region));
    pthread_mutex_unlock(&s_lock);
}
void gb_v41_selection_ready(int ready){pthread_mutex_lock(&s_lock);s_selection_ready=ready?1:0;add_self_locked();s_p2p_offer_tx=0;pthread_mutex_unlock(&s_lock);}

void gb_v4_online_configure(int enabled, const char *player_name, const char *host, uint16_t port) {
    int should_probe;
    pthread_mutex_lock(&s_lock);
    int name_changed = player_name && strcmp(s_name,player_name)!=0;
    s_enabled = enabled ? 1 : 0;
    if (!s_enabled) { atomic_store(&s_private_code_active, 0); atomic_store(&s_expected_players, 2); s_pending_group[0] = '\0'; s_pending_action = GBV4_ACTION_NONE; }
    clean_field(s_name,sizeof(s_name),player_name&&player_name[0]?player_name:"Player");
    clean_field(s_config_host,sizeof(s_config_host),host);
    s_smart_match = (s_config_host[0] == '\0' || strcmp(s_config_host, "AUTO") == 0 || strcmp(s_config_host, "auto") == 0);
    s_snapshot.smart_match = (uint8_t)s_smart_match;
    s_control_port = port ? port : GBV4_ADHOCCTL_PORT;
    clean_field(s_snapshot.player_name,sizeof(s_snapshot.player_name),s_name);
    seed_server_snapshot_locked();
    if(name_changed || s_self_mac[0]==0u) make_self_mac();
    // A room supplied by signaling already pins its relay. Probe the public relay
    // pool only in AUTO mode; avoid an unnecessary burst of DNS/connect attempts
    // when users are entering a private room or a quick-match assignment.
    should_probe = enabled && s_smart_match;
    pthread_mutex_unlock(&s_lock);
    if(!s_thread_started){atomic_store(&s_stop,0);if(pthread_create(&s_thread,NULL,client_thread,NULL)==0)s_thread_started=1;}
    if (should_probe) gb_v4_online_probe_servers();
}

void gb_v4_online_shutdown(void) { if(!s_thread_started)return; atomic_store(&s_stop,1); pthread_join(s_thread,NULL); s_thread_started=0; }
int gb_v4_online_enabled(void) { pthread_mutex_lock(&s_lock);int e=s_enabled;pthread_mutex_unlock(&s_lock);return e; }
int gb_v4_online_local_slot(void) {
    int slot = -1;
    pthread_mutex_lock(&s_lock);
    if (s_snapshot.in_room) {
        for (unsigned i = 0; i < s_snapshot.member_count && i < GB_V4_ONLINE_RACE_PLAYERS; i++) {
            if (s_snapshot.members[i].id == s_snapshot.self_id) { slot = (int)i; break; }
        }
    }
    pthread_mutex_unlock(&s_lock);
    return slot;
}
void gb_v4_online_get_snapshot(GbV4OnlineSnapshot *out) { if(!out)return;pthread_mutex_lock(&s_lock);*out=s_snapshot;pthread_mutex_unlock(&s_lock); }
int gb_v4_online_try_get_snapshot(GbV4OnlineSnapshot *out) {
    if(!out || pthread_mutex_trylock(&s_lock)!=0) return 0;
    *out=s_snapshot; pthread_mutex_unlock(&s_lock); return 1;
}
void gb_v4_online_refresh(void) {
    pthread_mutex_lock(&s_lock);
    s_pending_action = GBV4_ACTION_SCAN;
    pthread_mutex_unlock(&s_lock);
}
void gb_v4_online_probe_servers(void) {
    pthread_mutex_lock(&s_lock);
    seed_server_snapshot_locked();
    for (unsigned i = 0; i < s_snapshot.server_count; i++) {
        s_snapshot.servers[i].ping_ms = -1;
        s_snapshot.servers[i].jitter_ms = -1;
        s_snapshot.servers[i].loss_pct = 0;
        s_snapshot.servers[i].smart_score = 999999;
        s_snapshot.servers[i].state = 0u;
    }
    pthread_mutex_unlock(&s_lock);
    if (atomic_exchange(&s_probe_running, 1)) return;
    if (pthread_create(&s_probe_thread, NULL, probe_thread_main, NULL) != 0) {
        atomic_store(&s_probe_running, 0);
        return;
    }
    pthread_detach(s_probe_thread);
}

void gb_v4_online_select_server(uint8_t index) {
    unsigned count=(unsigned)(sizeof(kPublicServers)/sizeof(kPublicServers[0]));
    if (index >= count || index >= GB_V4_ONLINE_MAX_SERVERS) return;
    pthread_mutex_lock(&s_lock);
    snprintf(s_config_host, sizeof(s_config_host), "%s", kPublicServers[index].host);
    seed_server_snapshot_locked();
    s_snapshot.room_count = 0u;
    memset(s_rooms, 0, sizeof(s_rooms));
    for (unsigned i=0;i<s_snapshot.server_count;i++) s_snapshot.servers[i].selected=(uint8_t)(i==index);
    s_snapshot.selected_server=index;
    pthread_mutex_unlock(&s_lock);
    atomic_store(&s_force_reconnect, 1);
}

int gb_v4_online_select_best_server(void) {
    int best = -1, best_score = 0x7fffffff;
    pthread_mutex_lock(&s_lock);
    seed_server_snapshot_locked();
    for (unsigned i = 0; i < s_snapshot.server_count; i++) {
        const GbV4OnlineServer *srv = &s_snapshot.servers[i];
        if (srv->state == 1u && srv->ping_ms >= 0 && srv->smart_score < best_score) {
            best = (int)i;
            best_score = srv->smart_score;
        }
    }
    pthread_mutex_unlock(&s_lock);
    if (best >= 0) gb_v4_online_select_server((uint8_t)best);
    return best;
}

void gb_v4_online_set_smart_match(int enabled) {
    pthread_mutex_lock(&s_lock);
    s_smart_match = enabled ? 1 : 0;
    s_snapshot.smart_match = (uint8_t)s_smart_match;
    if (s_smart_match) snprintf(s_config_host, sizeof(s_config_host), "AUTO");
    pthread_mutex_unlock(&s_lock);
    if (enabled) {
        gb_v4_online_probe_servers();
        atomic_store(&s_force_reconnect, 1);
    }
}

void gb_v4_online_create_room(void) {
    pthread_mutex_lock(&s_lock);
    s_pending_action = GBV4_ACTION_CREATE;
    pthread_mutex_unlock(&s_lock);
}
void gb_v4_online_join_room(uint32_t room_id) {
    pthread_mutex_lock(&s_lock);
    s_pending_room_id = room_id;
    s_pending_action = GBV4_ACTION_JOIN;
    pthread_mutex_unlock(&s_lock);
}
int gb_v4_online_request_room_code(const char *code) {
    char normalized[5] = {0};
    char group[9] = {'G','B',0,0,0,0,'X','X','\0'};
    if (!code) return 0;
    for (int i = 0; i < 4; i++) {
        unsigned char ch = (unsigned char)code[i];
        if (ch >= 'a' && ch <= 'z') ch = (unsigned char)(ch - ('a' - 'A'));
        if (!((ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9'))) return 0;
        normalized[i] = (char)ch;
    }
    if (code[4] != '\0') return 0;
    if (!(normalized[0] || normalized[1] || normalized[2] || normalized[3])) return 0;
    memcpy(group + 2, normalized, 4u);
    /* P2P game ID + the same deterministic group is used by both endpoints. */
    gb_v41_p2p_mode(1);
    pthread_mutex_lock(&s_lock);
    memcpy(s_pending_group, group, sizeof(group));
    s_pending_action = GBV4_ACTION_JOIN_CODE;
    atomic_store(&s_private_code_active, 1);
    pthread_mutex_unlock(&s_lock);
    return 1;
}
int gb_v4_online_private_code_active(void) { return atomic_load(&s_private_code_active); }
void gb_v4_online_set_expected_players(uint8_t count) {
    if (count < 2u) count = 2u;
    if (count > GB_V4_ONLINE_RACE_PLAYERS) count = GB_V4_ONLINE_RACE_PLAYERS;
    atomic_store(&s_expected_players, (int)count);
}
uint8_t gb_v4_online_expected_players(void) {
    int count = atomic_load(&s_expected_players);
    if (count < 2 || count > GB_V4_ONLINE_RACE_PLAYERS) count = 2;
    return (uint8_t)count;
}
void gb_v4_online_leave_room(void) {
    pthread_mutex_lock(&s_lock);
    atomic_store(&s_private_code_active, 0);
    atomic_store(&s_expected_players, 2);
    s_pending_group[0] = '\0';
    s_pending_action = GBV4_ACTION_LEAVE;
    pthread_mutex_unlock(&s_lock);
}

void gb_v4_online_set_track(uint16_t track_id) {
    pthread_mutex_lock(&s_lock); if(s_snapshot.in_room && s_snapshot.self_id==s_snapshot.host_id){s_snapshot.track_id=track_id;broadcast_state_locked();} pthread_mutex_unlock(&s_lock);
}
void gb_v4_online_set_character(uint8_t character_id) {
    pthread_mutex_lock(&s_lock);
    s_local_character = character_id % 13u;
    InternalPeer *p=ensure_peer_locked(s_self_mac,s_name,0u);
    if(p)p->character=s_local_character;
    GbWireCharacter m;memset(&m,0,sizeof(m));
    m.h=make_wire_header(GB_WIRE_CHARACTER,(uint16_t)sizeof(m));m.character=s_local_character;
    relay_broadcast_locked(&m,sizeof(m));rebuild_members_locked();
    pthread_mutex_unlock(&s_lock);
}
void gb_v4_online_set_vehicle(uint8_t vehicle_id) {
    pthread_mutex_lock(&s_lock);
    s_local_vehicle = vehicle_id % 3u;
    InternalPeer *p=ensure_peer_locked(s_self_mac,s_name,0u);
    if(p)p->vehicle=s_local_vehicle;
    GbWireVehicle m;memset(&m,0,sizeof(m));
    m.h=make_wire_header(GB_WIRE_VEHICLE,(uint16_t)sizeof(m));m.vehicle=s_local_vehicle;
    relay_broadcast_locked(&m,sizeof(m));rebuild_members_locked();
    pthread_mutex_unlock(&s_lock);
}
void gb_v4_online_set_bot_count(uint8_t bot_count) {
    pthread_mutex_lock(&s_lock);
    if(s_snapshot.in_room && s_snapshot.self_id==s_snapshot.host_id) {
        unsigned humans=s_snapshot.member_count;
        unsigned maxBots=humans<6u ? 6u-humans : 0u;
        if(bot_count>maxBots)bot_count=(uint8_t)maxBots;
        s_snapshot.bot_count=bot_count; broadcast_state_locked();
    }
    pthread_mutex_unlock(&s_lock);
}
void gb_v4_online_set_show_names(int enabled) {
    pthread_mutex_lock(&s_lock);
    if(s_snapshot.in_room && s_snapshot.self_id==s_snapshot.host_id) {
        s_snapshot.show_names=enabled?1u:0u; broadcast_state_locked();
    }
    pthread_mutex_unlock(&s_lock);
}
void gb_v4_online_start_race(void) {
    pthread_mutex_lock(&s_lock);
    if(atomic_load(&s_p2p_mode))for(unsigned i=0;i<s_snapshot.member_count;i++)if(!s_snapshot.members[i].selected){pthread_mutex_unlock(&s_lock);return;}
    if (s_snapshot.in_room && s_snapshot.self_id==s_snapshot.host_id &&
        s_snapshot.member_count>=2u && s_snapshot.member_count<=GB_V4_ONLINE_RACE_PLAYERS) {
        GbWireStart m; memset(&m,0,sizeof(m));
        m.h=make_wire_header(GB_WIRE_START,(uint16_t)sizeof(m));
        uint64_t now=monotonic_ms();
        uint32_t room_hash=s_snapshot.room_id ? s_snapshot.room_id : fnv1a32(s_group,8u);
        m.match_epoch=(uint32_t)((now ^ room_hash ^ s_wire_seq) & 0x7fffffffu);
        if(m.match_epoch==0u)m.match_epoch=1u;
        m.match_seed=(now<<21) ^ ((uint64_t)room_hash<<7) ^ id_from_mac(s_self_mac);
        m.track_id=s_snapshot.track_id;
        m.slot_count=s_snapshot.member_count;
        m.bot_count=s_snapshot.bot_count; m.show_names=s_snapshot.show_names;
        for(unsigned i=0;i<m.slot_count;i++){
            m.owners[i]=s_snapshot.members[i].id;
            m.characters[i]=s_snapshot.members[i].character;
            m.vehicles[i]=s_snapshot.members[i].vehicle;
        }
        {
            uint64_t start_now=monotonic_ms();
            for(int i=0;i<GBV4_INTERNAL_PEERS;i++) if(s_peers[i].used) {
                s_peers[i].race_dropped=0u;
                s_peers[i].last_rx_ms=start_now;
            }
        }
        s_snapshot.match_epoch=m.match_epoch;
        s_snapshot.match_seed=m.match_seed;
        s_snapshot.launch_slot_count=m.slot_count;
        memcpy(s_snapshot.launch_owner,m.owners,sizeof(m.owners));
        memcpy(s_snapshot.launch_character,m.characters,sizeof(m.characters));
        memcpy(s_snapshot.launch_vehicle,m.vehicles,sizeof(m.vehicles));
        s_snapshot.race_started=1u;
        freeze_race_slots_locked();
        broadcast_state_locked();
    }
    pthread_mutex_unlock(&s_lock);
}
void gb_v4_online_end_race(void) {
    pthread_mutex_lock(&s_lock);
    if (s_snapshot.in_room && s_snapshot.self_id==s_snapshot.host_id) {
        s_snapshot.race_started=0u;
        broadcast_state_locked();
        snprintf(s_snapshot.status,sizeof(s_snapshot.status),"Resultados / preparando siguiente carrera");
    }
    pthread_mutex_unlock(&s_lock);
}
void gb_v4_online_reset_points(void) {
    pthread_mutex_lock(&s_lock); if(s_snapshot.in_room && s_snapshot.self_id==s_snapshot.host_id){for(int i=0;i<GBV4_INTERNAL_PEERS;i++)if(s_peers[i].used){s_peers[i].points=s_peers[i].races=s_peers[i].wins=s_peers[i].podiums=s_peers[i].collected=0u;s_peers[i].best_ms=0u;}GbWireHeader m=make_wire_header(GB_WIRE_RESET,(uint16_t)sizeof(m));relay_broadcast_locked(&m,sizeof(m));rebuild_members_locked();} pthread_mutex_unlock(&s_lock);
}
void gb_v4_online_send_result(uint8_t placement,uint16_t collected,uint32_t time_ms) {
    pthread_mutex_lock(&s_lock); if(s_snapshot.in_room){GbWireResult m;memset(&m,0,sizeof(m));m.h=make_wire_header(GB_WIRE_RESULT,(uint16_t)sizeof(m));m.placement=placement;m.collected=collected;m.time_ms=time_ms;InternalPeer *self=ensure_peer_locked(s_self_mac,s_name,0u);apply_result_locked(self,&m);relay_broadcast_locked(&m,sizeof(m));rebuild_members_locked();} pthread_mutex_unlock(&s_lock);
}
void gb_v4_online_send_input(uint32_t tick,uint16_t buttons,int8_t x,int8_t y) {
    pthread_mutex_lock(&s_lock); if(s_snapshot.in_room && s_relay_fd>=0){GbWireInput m;memset(&m,0,sizeof(m));m.h=make_wire_header(GB_WIRE_INPUT,(uint16_t)sizeof(m));m.tick=tick;m.buttons=buttons;m.stick_x=x;m.stick_y=y;relay_broadcast_locked(&m,sizeof(m));} pthread_mutex_unlock(&s_lock);
}

#else
void gb_v4_online_set_rom_fingerprint(const char *fingerprint) {
    char normalized[80] = {0};
    if (fingerprint && fingerprint[0] && !normalize_rom_fingerprint(fingerprint, normalized)) {
        normalized[0] = '\0';
    }
    pthread_mutex_lock(&s_lock);
    snprintf(s_rom_fingerprint, sizeof(s_rom_fingerprint), "%s", normalized);
    InternalPeer *self = ensure_peer_locked(s_self_mac, s_name, 0u);
    if (self) {
        snprintf(self->rom_fingerprint, sizeof(self->rom_fingerprint), "%s", s_rom_fingerprint);
    }
    s_last_rom_identity_tx = 0u;
    pthread_mutex_unlock(&s_lock);
}

void gb_v41_p2p_mode(int enabled){(void)enabled;}
int gb_v41_p2p_enabled(void){return 0;}
void gb_v41_region(const char*r){(void)r;}
void gb_v41_selection_ready(int r){(void)r;}
void gb_v4_online_configure(int enabled,const char *player_name,const char *host,uint16_t port){(void)enabled;(void)player_name;(void)host;(void)port;}
void gb_v4_online_shutdown(void){}
int gb_v4_online_enabled(void){return 0;}
int gb_v4_online_local_slot(void){return -1;}
void gb_v4_online_get_snapshot(GbV4OnlineSnapshot *out){if(out)memset(out,0,sizeof(*out));}
int gb_v4_online_try_get_snapshot(GbV4OnlineSnapshot *out){if(out)memset(out,0,sizeof(*out));return 0;}
void gb_v4_online_refresh(void){}
void gb_v4_online_probe_servers(void){}
void gb_v4_online_select_server(uint8_t index){(void)index;}
int gb_v4_online_select_best_server(void){return -1;}
void gb_v4_online_set_smart_match(int enabled){(void)enabled;}
void gb_v4_online_create_room(void){}
void gb_v4_online_join_room(uint32_t room_id){(void)room_id;}
int gb_v4_online_request_room_code(const char *code){(void)code;return 0;}
int gb_v4_online_private_code_active(void){return 0;}
void gb_v4_online_set_expected_players(uint8_t count){(void)count;}
uint8_t gb_v4_online_expected_players(void){return 2;}
void gb_v4_online_leave_room(void){}
void gb_v4_online_set_track(uint16_t track_id){(void)track_id;}
void gb_v4_online_set_character(uint8_t character_id){(void)character_id;}
void gb_v4_online_set_vehicle(uint8_t vehicle_id){(void)vehicle_id;}
void gb_v4_online_set_bot_count(uint8_t bot_count){(void)bot_count;}
void gb_v4_online_set_show_names(int enabled){(void)enabled;}
void gb_v4_online_start_race(void){}
void gb_v4_online_end_race(void){}
void gb_v4_online_reset_points(void){}
void gb_v4_online_send_result(uint8_t placement,uint16_t collected,uint32_t time_ms){(void)placement;(void)collected;(void)time_ms;}
void gb_v4_online_send_input(uint32_t tick,uint16_t buttons,int8_t x,int8_t y){(void)tick;(void)buttons;(void)x;(void)y;}
int gb_v4_online_take_notice(char *out,size_t cap){if(out&&cap)out[0]='\0';return 0;}
#endif

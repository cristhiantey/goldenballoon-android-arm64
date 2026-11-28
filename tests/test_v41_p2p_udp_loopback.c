/* Exercises the real P2P UDP envelope and peer-token/route checks on loopback.
 * This validates local packet transport, not Internet NAT traversal. */
#define _DEFAULT_SOURCE
#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <netdb.h>
#include <netinet/in.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/types.h>
#include <unistd.h>

#include "../platform/android/v41_p2p_udp.h"

static int make_socket(struct sockaddr_in *bound) {
    int fd = socket(AF_INET, SOCK_DGRAM, 0);
    if (fd < 0) return -1;
    memset(bound, 0, sizeof(*bound));
    bound->sin_family = AF_INET;
    bound->sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    bound->sin_port = 0;
    if (bind(fd, (struct sockaddr *)bound, sizeof(*bound)) < 0) {
        close(fd); return -1;
    }
    socklen_t len = sizeof(*bound);
    if (getsockname(fd, (struct sockaddr *)bound, &len) < 0) {
        close(fd); return -1;
    }
    return fd;
}

int main(int argc, char **argv) {
    struct sockaddr_in a_addr, b_addr;
    int a_fd = make_socket(&a_addr), b_fd = make_socket(&b_addr);
    if (a_fd < 0 || b_fd < 0) { perror("make_socket"); return 1; }
    GbP2pState a, b;
    memset(&a, 0, sizeof(a)); memset(&b, 0, sizeof(b));
    a.fd = a_fd; b.fd = b_fd;
    const uint8_t a_mac[6] = {2,1,2,3,4,5};
    const uint8_t b_mac[6] = {2,6,7,8,9,10};
    memcpy(a.mac, a_mac, sizeof(a_mac)); memcpy(b.mac, b_mac, sizeof(b_mac));
    memset(a.offer.token, 0xA5, sizeof(a.offer.token));
    memset(b.offer.token, 0x5A, sizeof(b.offer.token));
    const uint64_t now = 10000u;
    GbP2pPeer *ap = gb_p2p_peer(&a, b_mac, 1);
    GbP2pPeer *bp = gb_p2p_peer(&b, a_mac, 1);
    if (!ap || !bp) return 2;
    memcpy(ap->token, b.offer.token, sizeof(ap->token));
    memcpy(bp->token, a.offer.token, sizeof(bp->token));
    ap->route = b_addr; bp->route = a_addr;
    ap->last_ack = bp->last_ack = now;
    ap->rtt = bp->rtt = 1;

    uint8_t input[] = {0x47,0x42,0x56,0x34,6,0,4,3,2,1};
    /* Integration smoke tests pass the actual signaling room code through the
       direct data path. The native UDP token is separate from REST room tokens. */
    if (argc > 1) {
        if (strlen(argv[1]) != 4) { fprintf(stderr, "room code must be 4 characters\n"); return 8; }
        memcpy(input + 6, argv[1], 4);
    }
    uint8_t got_mac[6] = {0}, output[GB_P2P_MAX_PAYLOAD] = {0};
    size_t output_size = 0;
    if (!gb_p2p_send(&a, b_mac, input, sizeof(input), now)) {
        fprintf(stderr, "direct UDP send did not use the validated route\n"); return 3;
    }
    int received = gb_p2p_receive(&b, now + 1u, got_mac, output, &output_size);
    if (received != 1 || memcmp(got_mac, a_mac, sizeof(a_mac)) != 0 ||
        output_size != sizeof(input) || memcmp(output, input, sizeof(input)) != 0) {
        fprintf(stderr, "direct UDP packet failed peer-token/route/payload validation\n"); return 4;
    }
    ap->last_ack = 0;
    if (gb_p2p_send(&a, b_mac, input, sizeof(input), now + 2u)) {
        fprintf(stderr, "unvalidated peer should not be sent direct input\n"); return 5;
    }
    /* Simulate a probe reply arriving after a newer 500 ms probe has already
     * been sent. It remains valid for three seconds and must restore the route. */
    ap->probe_stamp = (uint32_t)(now + 2000u);
    if (!gb_p2p_packet(&b, bp, &a_addr, 2, (uint32_t)now, NULL, 0)) {
        fprintf(stderr, "could not send delayed probe ACK\n"); return 6;
    }
    received = gb_p2p_receive(&a, now + 1500u, got_mac, output, &output_size);
    if (received != 0 || !gb_p2p_direct(ap, now + 1500u)) {
        fprintf(stderr, "valid delayed probe ACK was rejected\n"); return 7;
    }
    close(a_fd); close(b_fd);
    puts("PASS real P2P UDP loopback packet/token/route validation");
    return 0;
}

/* V4.1/V4.7 IPv4 direct data path. Owned by v4_online_client's s_lock.
 * The public room service/Adhoc relay bootstraps peer identity and control, while
 * race INPUT packets prefer this STUN-assisted UDP route. Relay copies are used
 * only when a direct route is unavailable plus an occasional repair copy. This
 * is not a complete ICE/TURN stack; symmetric NAT/CGNAT may still need fallback.
 * Tokens validate room membership, but this legacy packet format is not encrypted.
 */
#ifndef GB_V41_P2P_UDP_H
#define GB_V41_P2P_UDP_H
#define GB_P2P_PEERS 6
#define GB_P2P_MAX_PAYLOAD 1200
#pragma pack(push, 1)
typedef struct GbP2pOffer {
    uint32_t public_ip, local_ip; /* network byte order */
    uint16_t public_port, local_port;
    uint8_t token[16];
    char region[4];
    uint8_t selected;
} GbP2pOffer;
typedef struct GbP2pPacket {
    uint8_t magic[4], token[16], mac[6], kind, reserved;
    uint32_t stamp;
    uint8_t payload[GB_P2P_MAX_PAYLOAD];
} GbP2pPacket;
#pragma pack(pop)
typedef struct GbP2pPeer {
    int used, rtt;
    uint8_t mac[6], token[16];
    struct sockaddr_in candidate[2], route;
    uint64_t last_ack, last_probe;
    uint32_t probe_stamp;
    uint32_t direct_tx_count; /* sparse relay repair cadence for direct inputs */
} GbP2pPeer;
typedef struct GbP2pState {
    int fd;
    struct sockaddr_in stun;
    uint8_t transaction[12], mac[6];
    GbP2pOffer offer;
    GbP2pPeer peers[GB_P2P_PEERS];
    uint64_t last_stun;
    int upnp_mapped;
} GbP2pState;
static void gb_p2p_close(GbP2pState *s) {
    if(s->fd>=0)close(s->fd);
    memset(s,0,sizeof(*s));s->fd=-1;
}
static int gb_p2p_random(void *p,size_t n) {
    int fd=open("/dev/urandom",O_RDONLY); if(fd<0)return 0;
    size_t done=0;while(done<n){ssize_t k=read(fd,(uint8_t*)p+done,n-done);if(k<=0){close(fd);return 0;}done+=(size_t)k;}
    close(fd);return 1;
}
static int gb_p2p_init(GbP2pState *s,const uint8_t mac[6]) {
    memset(s,0,sizeof(*s));s->fd=-1;
    if(!gb_p2p_random(s->offer.token,16)||!gb_p2p_random(s->transaction,12))return 0;
    s->fd=socket(AF_INET,SOCK_DGRAM,0);if(s->fd<0)return 0;
    struct sockaddr_in addr={0};addr.sin_family=AF_INET;
    if(bind(s->fd,(struct sockaddr*)&addr,sizeof(addr))<0){gb_p2p_close(s);return 0;}
    int flags=fcntl(s->fd,F_GETFL,0);
    if(flags<0||fcntl(s->fd,F_SETFL,flags|O_NONBLOCK)<0){gb_p2p_close(s);return 0;}
    socklen_t alen=sizeof(addr);getsockname(s->fd,(struct sockaddr*)&addr,&alen);
    s->offer.local_port=addr.sin_port;memcpy(s->mac,mac,6);
    struct addrinfo hints={0},*resolved=NULL;hints.ai_family=AF_INET;hints.ai_socktype=SOCK_DGRAM;
    const char *host=getenv("GB_P2P_STUN_HOST");if(!host||!*host)host="stun.l.google.com";
    if(getaddrinfo(host,"19302",&hints,&resolved)==0&&resolved){
        memcpy(&s->stun,resolved->ai_addr,sizeof(s->stun));freeaddrinfo(resolved);
        int route=socket(AF_INET,SOCK_DGRAM,0);
        if(route>=0){
            if(connect(route,(struct sockaddr*)&s->stun,sizeof(s->stun))==0){alen=sizeof(addr);if(getsockname(route,(struct sockaddr*)&addr,&alen)==0)s->offer.local_ip=addr.sin_addr.s_addr;}
            close(route);
        }
    }
    return 1;
}
static GbP2pPeer *gb_p2p_peer(GbP2pState *s,const uint8_t mac[6],int create) {
    GbP2pPeer *empty=NULL;
    for(int i=0;i<GB_P2P_PEERS;i++){GbP2pPeer*p=&s->peers[i];if(p->used&&!memcmp(p->mac,mac,6))return p;if(!p->used&&!empty)empty=p;}
    if(create&&empty){memset(empty,0,sizeof(*empty));empty->used=1;empty->rtt=-1;memcpy(empty->mac,mac,6);return empty;}
    return NULL;
}
static void gb_p2p_offer(GbP2pState*s,const uint8_t mac[6],const GbP2pOffer*o) {
    GbP2pPeer*p=gb_p2p_peer(s,mac,1);if(!p)return;
    if(memcmp(p->token,o->token,16)){p->last_ack=0;p->direct_tx_count=0;memset(&p->route,0,sizeof(p->route));}
    memcpy(p->token,o->token,16);
    p->candidate[0].sin_family=p->candidate[1].sin_family=AF_INET;
    p->candidate[0].sin_addr.s_addr=o->public_ip;p->candidate[0].sin_port=o->public_port;
    p->candidate[1].sin_addr.s_addr=o->local_ip;p->candidate[1].sin_port=o->local_port;
}
static int gb_p2p_packet(GbP2pState*s,GbP2pPeer*p,const struct sockaddr_in*to,int kind,uint32_t stamp,const void*data,size_t size){
    (void)p;
    if(s->fd<0||!to->sin_port||!to->sin_addr.s_addr||size>GB_P2P_MAX_PAYLOAD)return 0;
    GbP2pPacket packet={0};memcpy(packet.magic,"GBP1",4);memcpy(packet.token,s->offer.token,16);memcpy(packet.mac,s->mac,6);packet.kind=(uint8_t)kind;packet.stamp=htonl(stamp);
    if(size)memcpy(packet.payload,data,size);
    size_t n=offsetof(GbP2pPacket,payload)+size;
    return sendto(s->fd,&packet,n,0,(const struct sockaddr*)to,sizeof(*to))==(ssize_t)n;
}
static int gb_p2p_direct(GbP2pPeer*p,uint64_t now){return p&&p->last_ack&&now-p->last_ack<3000;}
static void gb_p2p_tick(GbP2pState*s,uint64_t now){
    if(s->fd<0)return;
    if(s->stun.sin_port&&(!s->last_stun||now-s->last_stun>=15000)){
        uint8_t q[20]={0,1,0,0,0x21,0x12,0xa4,0x42};
        if(gb_p2p_random(s->transaction,sizeof(s->transaction))) {
            memcpy(q+8,s->transaction,12);
            if(sendto(s->fd,q,sizeof(q),0,(struct sockaddr*)&s->stun,sizeof(s->stun))==(ssize_t)sizeof(q))s->last_stun=now;
        }
    }
    for(int i=0;i<GB_P2P_PEERS;i++){GbP2pPeer*p=&s->peers[i];if(!p->used||now-p->last_probe<500)continue;
        p->last_probe=now;p->probe_stamp=(uint32_t)now;
        for(int c=0;c<2;c++)gb_p2p_packet(s,p,&p->candidate[c],1,p->probe_stamp,NULL,0);
        if(p->route.sin_port)gb_p2p_packet(s,p,&p->route,1,p->probe_stamp,NULL,0);
    }
}
/* One nonblocking receive. 1=input, 0=control/discard, -1=socket drained. */
static int gb_p2p_receive(GbP2pState*s,uint64_t now,uint8_t mac[6],void*out,size_t*size){
    uint8_t b[sizeof(GbP2pPacket)+1];struct sockaddr_in from={0};socklen_t flen=sizeof(from);
    ssize_t n=recvfrom(s->fd,b,sizeof(b),0,(struct sockaddr*)&from,&flen);if(n<0)return -1;
    if(n>=20&&b[0]==1&&b[1]==1&&!memcmp(b+4,"\x21\x12\xa4\x42",4)&&!memcmp(b+8,s->transaction,12)&&
       from.sin_addr.s_addr==s->stun.sin_addr.s_addr&&from.sin_port==s->stun.sin_port){
        unsigned length=((unsigned)b[2]<<8)|b[3];if(length+20!=(unsigned)n||length%4)return 0;
        for(unsigned k=20;k+4<=(unsigned)n;){unsigned type=((unsigned)b[k]<<8)|b[k+1],len=((unsigned)b[k+2]<<8)|b[k+3];
            if(k+4+len>(unsigned)n)return 0;
            if(type==0x20&&len==8&&b[k+5]==1){uint16_t port;uint32_t ip;memcpy(&port,b+k+6,2);memcpy(&ip,b+k+8,4);if(!s->upnp_mapped)s->offer.public_port=port^htons(0x2112);s->offer.public_ip=ip^htonl(0x2112a442);}
            k+=4+((len+3)&~3u);
        }return 0;
    }
    if(n<(ssize_t)offsetof(GbP2pPacket,payload)||n>(ssize_t)sizeof(GbP2pPacket))return 0;
    GbP2pPacket packet;memcpy(&packet,b,(size_t)n);
    if(memcmp(packet.magic,"GBP1",4))return 0;
    /* Each offer carries the sender's token.  Validate against the peer
       record, rather than our own offer token, so direct packets work in
       both directions. */
    GbP2pPeer*p=gb_p2p_peer(s,packet.mac,0);if(!p)return 0;
    if(memcmp(packet.token,p->token,16))return 0;
    uint32_t stamp=ntohl(packet.stamp);
    if(packet.kind==1){gb_p2p_packet(s,p,&from,2,stamp,NULL,0);return 0;}
    if(packet.kind==2){
        /* Do not require the ACK to match only the most recent 500 ms probe.
         * Internet RTT can exceed the probe cadence; rejecting a valid older
         * probe leaves otherwise reachable peers stuck on relay indefinitely. */
        uint32_t age=(uint32_t)((uint32_t)now-stamp);
        if(age>3000u)return 0;
        int rtt=(int)age;
        if(!gb_p2p_direct(p,now)||p->rtt<0||rtt<=p->rtt||
           (from.sin_addr.s_addr==p->route.sin_addr.s_addr&&from.sin_port==p->route.sin_port)){
            p->route=from;p->rtt=rtt;
        }
        p->last_ack=now;return 0;
    }
    if(packet.kind!=3||!gb_p2p_direct(p,now)||from.sin_addr.s_addr!=p->route.sin_addr.s_addr||from.sin_port!=p->route.sin_port)return 0;
    *size=(size_t)n-offsetof(GbP2pPacket,payload);memcpy(out,packet.payload,*size);memcpy(mac,p->mac,6);return 1;
}
static int gb_p2p_send(GbP2pState*s,const uint8_t mac[6],const void*data,size_t n,uint64_t now){
    GbP2pPeer*p=gb_p2p_peer(s,mac,0);return gb_p2p_direct(p,now)&&gb_p2p_packet(s,p,&p->route,3,0,data,n);
}
#endif

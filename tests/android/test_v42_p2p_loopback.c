#define _DEFAULT_SOURCE
#include <arpa/inet.h>
#include <fcntl.h>
#include <netdb.h>
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <stdio.h>
#include <string.h>
#include <sys/socket.h>
#include <unistd.h>
#include "../../platform/android/v41_p2p_udp.h"

static int endpoint(GbP2pState *s,const uint8_t mac[6],uint8_t token){
    memset(s,0,sizeof(*s));s->fd=socket(AF_INET,SOCK_DGRAM,0);
    if(s->fd<0)return 0;
    struct sockaddr_in addr={0};addr.sin_family=AF_INET;addr.sin_addr.s_addr=htonl(INADDR_LOOPBACK);
    if(bind(s->fd,(struct sockaddr*)&addr,sizeof(addr))<0)return 0;
    socklen_t length=sizeof(addr);if(getsockname(s->fd,(struct sockaddr*)&addr,&length)<0)return 0;
    fcntl(s->fd,F_SETFL,O_NONBLOCK);memcpy(s->mac,mac,6);
    s->offer.local_ip=addr.sin_addr.s_addr;s->offer.local_port=addr.sin_port;
    memset(s->offer.token,token,16);return 1;
}
int main(void){
    GbP2pState a,b;uint8_t amac[6]={1,2,3,4,5,6},bmac[6]={6,5,4,3,2,1};
    uint8_t source[6],body[1200];size_t length=0;int r;
    if(!endpoint(&a,amac,0x11)||!endpoint(&b,bmac,0x22))return 1;
    gb_p2p_offer(&a,bmac,&b.offer);gb_p2p_offer(&b,amac,&a.offer);
    gb_p2p_tick(&a,1000);
    r=gb_p2p_receive(&b,1001,source,body,&length);if(r!=0)return 2;
    r=gb_p2p_receive(&a,1002,source,body,&length);if(r!=0||!gb_p2p_direct(gb_p2p_peer(&a,bmac,0),1002))return 3;
    if(!gb_p2p_send(&a,bmac,"OK",2,1003))return 4;
    r=gb_p2p_receive(&b,1004,source,body,&length);
    /* A peer must first have a validated return route; exchange B's probe. */
    if(r!=0)return 5;
    gb_p2p_tick(&b,1100);
    if(gb_p2p_receive(&a,1101,source,body,&length)!=0)return 6;
    if(gb_p2p_receive(&b,1102,source,body,&length)!=0)return 7;
    if(!gb_p2p_send(&a,bmac,"OK",2,1103))return 8;
    r=gb_p2p_receive(&b,1104,source,body,&length);
    if(r!=1||length!=2||memcmp(body,"OK",2)||memcmp(source,amac,6))return 9;
    gb_p2p_close(&a);gb_p2p_close(&b);puts("PASS V4.2 UDP direct loopback");return 0;
}

/* Optional UPnP IGD UDP mapping for GoldenBalloon direct P2P.
 * Best effort only: routers may disable UPnP, use IPv6/CGNAT, or reject mapping.
 * Mapping leases are finite (one hour); STUN hole punching remains the fallback.
 */
#ifndef GB_V41_P2P_UPNP_H
#define GB_V41_P2P_UPNP_H
#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <netdb.h>
#include <netinet/in.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/select.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <sys/types.h>
#include <unistd.h>

#define GB_UPNP_XML_MAX 32768u
#define GB_UPNP_HTTP_TIMEOUT_MS 650

static const char *gb_upnp_find_ci(const char *haystack, const char *needle) {
    if (!haystack || !needle || !*needle) return NULL;
    size_t n = strlen(needle);
    for (const char *p = haystack; *p; ++p)
        if (strncasecmp(p, needle, n) == 0) return p;
    return NULL;
}

static int gb_upnp_tag(const char *begin, const char *end, const char *tag,
                       char *out, size_t cap) {
    if (!begin || !end || !tag || !out || cap == 0 || begin >= end) return 0;
    char open[80], close[80];
    if (snprintf(open, sizeof(open), "<%s>", tag) >= (int)sizeof(open) ||
        snprintf(close, sizeof(close), "</%s>", tag) >= (int)sizeof(close)) return 0;
    const char *a = gb_upnp_find_ci(begin, open);
    if (!a || a >= end) return 0;
    a += strlen(open);
    const char *b = gb_upnp_find_ci(a, close);
    if (!b || b > end || (size_t)(b-a) >= cap) return 0;
    size_t n=(size_t)(b-a);
    while(n && (*a==' '||*a=='\r'||*a=='\n'||*a=='\t')){a++;n--;}
    while(n && (a[n-1]==' '||a[n-1]=='\r'||a[n-1]=='\n'||a[n-1]=='\t'))n--;
    memcpy(out,a,n);out[n]='\0';return n>0;
}

typedef struct GbUpnpUrl { char host[128]; uint16_t port; char path[512]; } GbUpnpUrl;
static int gb_upnp_parse_url(const char *text, GbUpnpUrl *u) {
    if (!text || !u || strncmp(text,"http://",7)!=0) return 0;
    const char *authority=text+7,*slash=strchr(authority,'/');
    size_t an=slash?(size_t)(slash-authority):strlen(authority);
    if(an==0||an>=sizeof(u->host))return 0;
    const char *colon=NULL;
    for(size_t i=0;i<an;i++)if(authority[i]==':')colon=authority+i;
    size_t hn=colon?(size_t)(colon-authority):an;
    if(hn==0||hn>=sizeof(u->host))return 0;
    memcpy(u->host,authority,hn);u->host[hn]='\0';
    u->port=80;
    if(colon){char pbuf[8];size_t pn=an-hn-1;if(!pn||pn>=sizeof(pbuf))return 0;memcpy(pbuf,colon+1,pn);pbuf[pn]='\0';char *ep=NULL;long p=strtol(pbuf,&ep,10);if(!ep||*ep||p<1||p>65535)return 0;u->port=(uint16_t)p;}
    snprintf(u->path,sizeof(u->path),"%s",slash?slash:"/");
    return 1;
}

static int gb_upnp_connect_timeout(int fd, const struct sockaddr *addr,
                                   socklen_t addrlen, int timeout_ms) {
    int flags=fcntl(fd,F_GETFL,0);if(flags<0)return 0;
    if(fcntl(fd,F_SETFL,flags|O_NONBLOCK)<0)return 0;
    int rc=connect(fd,addr,addrlen);
    if(rc<0&&errno!=EINPROGRESS){fcntl(fd,F_SETFL,flags);return 0;}
    if(rc<0){fd_set wfds;FD_ZERO(&wfds);FD_SET(fd,&wfds);struct timeval tv={timeout_ms/1000,(timeout_ms%1000)*1000};
        rc=select(fd+1,NULL,&wfds,NULL,&tv);
        if(rc<=0){fcntl(fd,F_SETFL,flags);return 0;}
        int error=0;socklen_t len=sizeof(error);
        if(getsockopt(fd,SOL_SOCKET,SO_ERROR,&error,&len)<0||error){fcntl(fd,F_SETFL,flags);return 0;}
    }
    if(fcntl(fd,F_SETFL,flags)<0)return 0;
    struct timeval tv={timeout_ms/1000,(timeout_ms%1000)*1000};
    (void)setsockopt(fd,SOL_SOCKET,SO_RCVTIMEO,&tv,sizeof(tv));
    (void)setsockopt(fd,SOL_SOCKET,SO_SNDTIMEO,&tv,sizeof(tv));
    return 1;
}

static int gb_upnp_http(const GbUpnpUrl *url, const char *method,
                        const char *extra_headers, const char *body,
                        char *response, size_t cap) {
    if(!url||!method||!response||cap<256)return 0;
    struct addrinfo hints={0},*res=NULL;hints.ai_family=AF_INET;hints.ai_socktype=SOCK_STREAM;
    char service[8];snprintf(service,sizeof(service),"%u",url->port);
    if(getaddrinfo(url->host,service,&hints,&res)!=0||!res)return 0;
    int fd=socket(res->ai_family,res->ai_socktype,res->ai_protocol);
    if(fd<0){freeaddrinfo(res);return 0;}
    if(!gb_upnp_connect_timeout(fd,res->ai_addr,(socklen_t)res->ai_addrlen,GB_UPNP_HTTP_TIMEOUT_MS)){
        close(fd);freeaddrinfo(res);return 0;
    }
    freeaddrinfo(res);
    size_t body_len=body?strlen(body):0;
    char header[2048];
    int hn=snprintf(header,sizeof(header),"%s %s HTTP/1.1\r\nHost: %s:%u\r\nConnection: close\r\n%sContent-Length: %zu\r\n\r\n",
        method,url->path,url->host,url->port,extra_headers?extra_headers:"",body_len);
    if(hn<0||(size_t)hn>=sizeof(header)){close(fd);return 0;}
    size_t total=(size_t)hn+body_len,done=0;
    while(done<total){const char *chunk;size_t remain;
        if(done<(size_t)hn){chunk=header+done;remain=(size_t)hn-done;}
        else {size_t boff=done-(size_t)hn;chunk=body+boff;remain=body_len-boff;}
        ssize_t n=send(fd,chunk,remain,0);if(n<=0){close(fd);return 0;}done+=(size_t)n;
    }
    size_t used=0;while(used+1<cap){ssize_t n=recv(fd,response+used,cap-used-1,0);if(n>0){used+=(size_t)n;response[used]='\0';if(used>=4&&gb_upnp_find_ci(response,"\r\n\r\n")){
                const char *sep=strstr(response,"\r\n\r\n");
                const char *cl=gb_upnp_find_ci(response,"content-length:");
                if(sep&&cl){long expected=strtol(cl+15,NULL,10);size_t received=used-(size_t)(sep+4-response);if(expected>=0&&received>=(size_t)expected)break;}
            }}else break;}
    close(fd);
    if(used==0)return 0;
    response[used]='\0';
    return strncmp(response,"HTTP/1.1 200",12)==0||strncmp(response,"HTTP/1.0 200",12)==0||
           strncmp(response,"HTTP/1.1 500",12)==0||strncmp(response,"HTTP/1.0 500",12)==0;
}

/* Discovers a LAN IGD and requests a short-lived UDP forwarding entry. The
 * caller must run this off the race/network worker; failure is a normal result. */
static int gb_p2p_upnp_map_udp(uint32_t local_ip_be, uint16_t local_port_be,
                               uint16_t *external_port_be) {
    if(!local_ip_be||!local_port_be||!external_port_be)return 0;
    int fd=socket(AF_INET,SOCK_DGRAM,0);if(fd<0)return 0;
    struct timeval tv={0,500000};(void)setsockopt(fd,SOL_SOCKET,SO_RCVTIMEO,&tv,sizeof(tv));
    struct sockaddr_in local={0};local.sin_family=AF_INET;local.sin_addr.s_addr=local_ip_be;
    (void)bind(fd,(struct sockaddr*)&local,sizeof(local));
    struct in_addr iface={.s_addr=local_ip_be};(void)setsockopt(fd,IPPROTO_IP,IP_MULTICAST_IF,&iface,sizeof(iface));
    struct sockaddr_in ssdp={0};ssdp.sin_family=AF_INET;ssdp.sin_port=htons(1900);ssdp.sin_addr.s_addr=inet_addr("239.255.255.250");
    static const char query[]="M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n";
    (void)sendto(fd,query,sizeof(query)-1,0,(struct sockaddr*)&ssdp,sizeof(ssdp));
    char discovery[4096]={0};ssize_t got=recv(fd,discovery,sizeof(discovery)-1,0);close(fd);if(got<=0)return 0;discovery[got]='\0';
    char location[512]={0};const char *loc=gb_upnp_find_ci(discovery,"location:");if(!loc)return 0;
    loc+=9;while(*loc==' '||*loc=='\t')loc++;size_t ln=0;while(loc[ln]&&loc[ln]!='\r'&&loc[ln]!='\n'&&ln+1<sizeof(location))ln++;if(!ln)return 0;memcpy(location,loc,ln);location[ln]='\0';
    GbUpnpUrl description_url;if(!gb_upnp_parse_url(location,&description_url))return 0;
    char response[GB_UPNP_XML_MAX+4096]={0};if(!gb_upnp_http(&description_url,"GET",NULL,NULL,response,sizeof(response)))return 0;
    char *xml=strstr(response,"\r\n\r\n");if(!xml)return 0;xml+=4;
    char url_base[512]={0};(void)gb_upnp_tag(xml,response+strlen(response),"URLBase",url_base,sizeof(url_base));
    char service_type[128]={0},control_path[512]={0};
    const char *cursor=xml;
    while((cursor=gb_upnp_find_ci(cursor,"<service>"))!=NULL){const char *end=gb_upnp_find_ci(cursor,"</service>");if(!end)break;
        char type[128]={0},control[512]={0};
        if(gb_upnp_tag(cursor,end,"serviceType",type,sizeof(type))&&
           (strstr(type,"WANIPConnection")||strstr(type,"WANPPPConnection"))&&
           gb_upnp_tag(cursor,end,"controlURL",control,sizeof(control))){
            snprintf(service_type,sizeof(service_type),"%s",type);snprintf(control_path,sizeof(control_path),"%s",control);break;
        }cursor=end+10;
    }
    if(!service_type[0]||!control_path[0])return 0;
    GbUpnpUrl control_url;
    if(strncmp(control_path,"http://",7)==0){if(!gb_upnp_parse_url(control_path,&control_url))return 0;}
    else {
        GbUpnpUrl base_url;
        if (!(url_base[0] && gb_upnp_parse_url(url_base, &base_url))) base_url=description_url;
        char path[512];
        if(control_path[0]=='/')snprintf(path,sizeof(path),"%s",control_path);
        else {
            char *last=strrchr(base_url.path,'/');if(last)*last='\0';
            size_t root_len=strlen(base_url.path),child_len=strlen(control_path);
            if(root_len+1u+child_len>=sizeof(path))return 0;
            memcpy(path,base_url.path,root_len);path[root_len]='/';
            memcpy(path+root_len+1u,control_path,child_len+1u);
        }
        control_url=base_url;snprintf(control_url.path,sizeof(control_url.path),"%s",path);
    }
    struct in_addr local_addr={.s_addr=local_ip_be};char internal_ip[INET_ADDRSTRLEN];
    if(!inet_ntop(AF_INET,&local_addr,internal_ip,sizeof(internal_ip)))return 0;
    unsigned port=ntohs(local_port_be);char soap[2048];
    int sn=snprintf(soap,sizeof(soap),
      "<?xml version=\"1.0\"?>"
      "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
      "<s:Body><u:AddPortMapping xmlns:u=\"%s\"><NewRemoteHost></NewRemoteHost>"
      "<NewExternalPort>%u</NewExternalPort><NewProtocol>UDP</NewProtocol><NewInternalPort>%u</NewInternalPort>"
      "<NewInternalClient>%s</NewInternalClient><NewEnabled>1</NewEnabled>"
      "<NewPortMappingDescription>GoldenBalloon-P2P</NewPortMappingDescription><NewLeaseDuration>3600</NewLeaseDuration>"
      "</u:AddPortMapping></s:Body></s:Envelope>",service_type,port,port,internal_ip);
    if(sn<0||(size_t)sn>=sizeof(soap))return 0;
    char soap_action[256];snprintf(soap_action,sizeof(soap_action),"SOAPAction: \"%s#AddPortMapping\"\r\nContent-Type: text/xml; charset=\"utf-8\"\r\n",service_type);
    memset(response,0,sizeof(response));
    if(!gb_upnp_http(&control_url,"POST",soap_action,soap,response,sizeof(response)))return 0;
    if(strncmp(response,"HTTP/1.1 200",12)!=0&&strncmp(response,"HTTP/1.0 200",12)!=0)return 0;
    *external_port_be=local_port_be;return 1;
}
#endif

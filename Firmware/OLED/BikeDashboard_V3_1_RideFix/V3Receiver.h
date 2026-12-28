#pragma once
#include <stdint.h>
#include <stddef.h>
#include <string.h>

namespace bikev3 {
constexpr uint8_t MARKER=0xB3, CHUNK=12;
constexpr size_t MAX_BODY=256, MAX_SEGMENTS=32;
enum State:uint8_t { IDLE,ACTIVE,REROUTE,GPS,ARRIVED,WAIT,STALE,SOURCE,HEAD };
struct Segment { uint8_t x1,y1,x2,y2; };
struct Snapshot {
 uint8_t state=0,maneuver=0,next=0,shape=0,circulation=0,heading=0,flags=0;
 int32_t turn=-1,remaining=-1,seconds=-1;int16_t eta=-1;
 char exit[5]{},road[16]{},lane[16]{};
 uint8_t count=0,x=0,y=0;
 Segment segments[MAX_SEGMENTS]{};
};
inline uint32_t read32(const uint8_t* p){
 return uint32_t(p[0])|(uint32_t(p[1])<<8)|(uint32_t(p[2])<<16)|(uint32_t(p[3])<<24);
}
inline uint16_t read16(const uint8_t* p){return uint16_t(p[0])|(uint16_t(p[1])<<8);}
inline uint32_t crc32(const uint8_t* p,size_t n){
 uint32_t crc=0xffffffffu;
 for(size_t i=0;i<n;i++){crc^=p[i];for(int j=0;j<8;j++)crc=(crc>>1)^((crc&1)?0xedb88320u:0);}
 return ~crc;
}
inline bool newer(uint32_t a,uint32_t b){uint32_t d=a-b;return d!=0&&d<0x80000000u;}
inline bool range(int32_t x,int32_t max){return x>=-1&&x<=max;}
inline bool validExit(const char* s){
 size_t n=strlen(s);if(n==0)return true;if(n>4||s[0]<'1'||s[0]>'9')return false;
 int digits=0;for(size_t i=0;i<n;i++){if(s[i]>='0'&&s[i]<='9'){if(++digits>3)return false;}else if(i!=n-1||s[i]<'A'||s[i]>'Z')return false;}
 return true;
}
inline bool readText(const uint8_t* b,size_t n,size_t &pos,char* dst,size_t max){
 if(pos>=n)return false;
 size_t len=b[pos++];if(len>max||len>n-pos)return false;
 for(size_t i=0;i<len;i++){if(b[pos+i]<32||b[pos+i]>126)return false;dst[i]=char(b[pos+i]);}
 dst[len]=0;pos+=len;return true;
}
inline bool decode(const uint8_t* b,size_t size,Snapshot &output){
 if(size<30||size>MAX_BODY||crc32(b,size-4)!=read32(b+size-4))return false;
 size_t n=size-4,pos=0;Snapshot s{};
 if(b[pos++]!=3)return false;
 s.state=b[pos++];s.maneuver=b[pos++];s.next=b[pos++];s.shape=b[pos++];
 s.circulation=b[pos++];s.heading=b[pos++];s.flags=b[pos++];
 if(s.state>HEAD||s.maneuver>33||s.next>33||s.shape>33||s.circulation>2||s.heading>8||(s.flags&~15u))return false;
 s.turn=int32_t(read32(b+pos));pos+=4;s.remaining=int32_t(read32(b+pos));pos+=4;
 s.seconds=int32_t(read32(b+pos));pos+=4;s.eta=int16_t(read16(b+pos));pos+=2;
 if(!range(s.turn,9999999)||!range(s.remaining,9999999)||!range(s.seconds,5999940)||!range(s.eta,1439))return false;
 if(!readText(b,n,pos,s.exit,4)||!readText(b,n,pos,s.road,15)||!readText(b,n,pos,s.lane,15)||!validExit(s.exit))return false;
 if(pos>=n)return false;
 s.count=b[pos++];if(s.count>MAX_SEGMENTS)return false;
 if(s.count){
  if(n-pos!=size_t(2+4*s.count))return false;
  s.x=b[pos++];s.y=b[pos++];if(s.x<2||s.x>125||s.y<16||s.y>45)return false;
  for(int j=0;j<s.count;j++){
   Segment &seg=s.segments[j];seg.x1=b[pos++];seg.y1=b[pos++];seg.x2=b[pos++];seg.y2=b[pos++];
   if(seg.x1>127||seg.x2>127||seg.y1<14||seg.y1>47||seg.y2<14||seg.y2>47)return false;
  }
 }
 if(pos!=n)return false;
 bool active=s.state==ACTIVE;
 if(active!=(s.maneuver!=0))return false;
 if(!active&&(s.turn!=-1||s.remaining!=-1||s.seconds!=-1||s.eta!=-1||*s.exit||*s.road||*s.lane||s.next||s.count))return false;
 if(s.heading&&s.state!=HEAD)return false;
 if(s.maneuver!=9&&(s.shape||s.circulation))return false;
 if(s.shape!=0&&s.shape!=1&&s.shape!=2&&s.shape!=3&&s.shape!=4&&s.shape!=5&&s.shape!=6&&s.shape!=15&&s.shape!=16)return false;
 if(*s.exit&&s.maneuver!=9&&s.maneuver!=12&&s.maneuver!=13&&s.maneuver!=23&&s.maneuver!=24&&s.maneuver!=25&&s.maneuver!=26)return false;
 if((s.flags&2)&&(!active||s.turn!=0))return false;
 if((s.flags&4)&&(!active||s.turn!=-1||(s.flags&2)))return false;
 if((s.flags&8)&&(!active||(s.flags&7)||s.turn!=-1||s.remaining!=-1||s.seconds!=-1||s.eta!=-1||s.count||s.next||*s.lane))return false;
 output=s;return true;
}
// ASCII transport helpers. Strict URL-safe alphabet and canonical final bits.
inline int digit(uint8_t c){
 if(c>='A'&&c<='Z')return c-'A';
 if(c>='a'&&c<='z')return c-'a'+26;
 if(c>='0'&&c<='9')return c-'0'+52;
 if(c=='-')return 62;
 if(c=='_')return 63;
 return -1;
}
class Receiver {
 uint8_t buffer[MAX_BODY]{};size_t used=0;uint32_t seq=0,committed=0,started=0;
 uint8_t next=0,total=0,chunkSize=0;bool pending=false,hasCommitted=false;
public:
 enum Result { REJECTED, PARTIAL, COMMITTED };
 void clear(){pending=false;hasCommitted=false;used=0;next=total=chunkSize=0;}
 void expire(uint32_t now){if(pending&&uint32_t(now-started)>(chunkSize==8?6000u:3000u)){pending=false;used=0;}}
private:
 Result part(uint32_t id,uint8_t index,uint8_t count,const uint8_t* bytes,size_t chunk,uint8_t limit,uint32_t now,Snapshot &out){
  expire(now);
  if(count==0||count>(MAX_BODY+limit-1)/limit||index>=count||chunk==0||chunk>limit||(index<count-1&&chunk!=limit))return REJECTED;
  if(hasCommitted&&!newer(id,committed))return REJECTED;
  if(index==0){
   if(pending&&id!=seq&&!newer(id,seq))return REJECTED;
   pending=true;seq=id;started=now;used=0;next=0;total=count;chunkSize=limit;
  }
  if(!pending||id!=seq||count!=total||index!=next||chunkSize!=limit||used+chunk>MAX_BODY)return REJECTED;
  memcpy(buffer+used,bytes,chunk);used+=chunk;next++;
  if(next<total)return PARTIAL;
  pending=false;
  if(!decode(buffer,used,out))return REJECTED;
  committed=seq;hasCommitted=true;return COMMITTED;
 }
public:
 Result receive(const uint8_t* p,size_t len,uint32_t now,Snapshot &out){
  if(len<9||len>20||p[0]!=MARKER||p[1]!=3)return REJECTED;
  return part(read32(p+2),p[6],p[7],p+8,len-8,CHUNK,now,out);
 }
 Result receiveAscii(const uint8_t* p,size_t len,uint32_t now,Snapshot &out){
  if(len<11||len>20||p[0]!='~')return REJECTED;
  uint32_t id=0;
  for(int i=1;i<=6;i++){int d=digit(p[i]);if(d<0||(i==1&&d>3))return REJECTED;id=(id<<6)|uint32_t(d);}
  int index=digit(p[7]),count=digit(p[8]);if(index<0||count<1)return REJECTED;
  uint8_t bytes[8]{};size_t n=0;uint32_t bits=0;int nb=0;
  for(size_t i=9;i<len;i++){
   int d=digit(p[i]);if(d<0)return REJECTED;
   bits=(bits<<6)|uint32_t(d);nb+=6;
   if(nb>=8){nb-=8;if(n>=8)return REJECTED;bytes[n++]=uint8_t(bits>>nb);bits&=(1u<<nb)-1;}
  }
  if(nb>=6||bits!=0||n==0)return REJECTED;
  return part(id,uint8_t(index),uint8_t(count),bytes,n,8,now,out);
 }
};
}

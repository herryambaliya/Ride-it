#pragma once
#include "V3Receiver.h"
namespace localmap {
constexpr uint8_t MAX_ROADS=14,MAX_ROUTE=12;
constexpr uint8_t MAX_DATA=8+4*(MAX_ROADS+MAX_ROUTE);
struct Frame{
 uint8_t source=0,roads=0,route=0;
 bikev3::Segment segments[MAX_ROADS+MAX_ROUTE]{};
};
inline bool decode(const uint8_t* b,size_t n,Frame& out){
 if(n<8||n>MAX_DATA||b[0]!=1||bikev3::crc32(b,n-4)!=bikev3::read32(b+n-4))return false;
 Frame f; f.source=b[1];f.roads=b[2];f.route=b[3];
 if(f.source>3||f.roads>MAX_ROADS||f.route>MAX_ROUTE||n!=size_t(8+4*(f.roads+f.route)))return false;
 if((f.source==0&&(f.roads||f.route))||(f.source!=0&&!f.roads)||(f.source!=2&&f.route)||(f.source==2&&!f.route))return false;
 for(unsigned i=0;i<unsigned(f.roads+f.route);i++){
  bikev3::Segment s{b[4+4*i],b[5+4*i],b[6+4*i],b[7+4*i]};
  if(s.x1>127||s.x2>127||s.y1<14||s.y1>47||s.y2<14||s.y2>47)return false;
  f.segments[i]=s;
 }
 out=f;return true;
}
class Receiver{
 uint8_t buf[MAX_DATA]{};
 size_t used=0;
 uint32_t seq=0,committed=0,started=0;
 uint8_t next=0,total=0;
 bool pending=false,hasCommitted=false;
public:
 enum Result {REJECTED,PARTIAL,COMMITTED};
 void clear(){pending=false;hasCommitted=false;used=0;next=total=0;}
 Result receive(const uint8_t* p,size_t len,uint32_t now,Frame& out){
  if(pending&&uint32_t(now-started)>6500){pending=false;used=0;}
  if(len<11||len>20||p[0]!='^')return REJECTED;
  uint32_t id=0;
  for(int i=1;i<=6;i++){int d=bikev3::digit(p[i]);if(d<0||(i==1&&d>3))return REJECTED;id=(id<<6)|uint32_t(d);}
  int index=bikev3::digit(p[7]),count=bikev3::digit(p[8]);
  if(index<0||count<1||count>(MAX_DATA+7)/8||index>=count)return REJECTED;
  uint8_t bytes[8]{};size_t n=0;uint32_t bits=0;int nb=0;
  for(size_t i=9;i<len;i++){
   int d=bikev3::digit(p[i]);if(d<0)return REJECTED;
   bits=(bits<<6)|uint32_t(d);nb+=6;
   if(nb>=8){nb-=8;if(n>=8)return REJECTED;bytes[n++]=uint8_t(bits>>nb);bits&=(1u<<nb)-1;}
  }
  if(nb>=6||bits!=0||n==0||(index<count-1&&n!=8))return REJECTED;
  if(hasCommitted&&!bikev3::newer(id,committed))return REJECTED;
  if(index==0){
   if(pending&&id!=seq&&!bikev3::newer(id,seq))return REJECTED;
   pending=true;seq=id;total=count;next=0;used=0;started=now;
  }
  if(!pending||id!=seq||total!=count||next!=index||used+n>sizeof(buf))return REJECTED;
  memcpy(buf+used,bytes,n);used+=n;next++;
  if(next<total)return PARTIAL;
  pending=false;if(!decode(buf,used,out))return REJECTED;
  committed=id;hasCommitted=true;return COMMITTED;
 }
};
}

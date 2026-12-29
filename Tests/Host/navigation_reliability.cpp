#include "BikeDashboard_V3_1_RideFix.ino"
#include <cassert>
#include <fstream>
#include <iostream>
#include <string>
int main(int argc,char**argv){
 assert(argc==2);
 setup();connected.store(true);resetSession();
 page=NAV_MORE;stepPage(true);assert(page==STREET);render();stepPage(true);assert(page==SPEED);stepPage(false);assert(page==STREET);stepPage(false);assert(page==NAV_MORE);
 std::ifstream in(argv[1]);std::string f;
 bool routeChecked=false,heldChecked=false;
 while(std::getline(in,f)){
  if(f=="#held"){
   assert(routePageAvailable()&&v3Snapshot.y==40&&remaining=="2.4km");
   page=NAV_MORE;stepPage(true);assert(page==MAP);render();
   fakeTime+=9001;assert(!routePageAvailable());render();assert(page==NAVIGATION);
   lastNav=millis();assert(routePageAvailable());
   page=SPEED;stepPage(false);assert(page==STREET);stepPage(false);assert(page==MAP);
   testMode=true;assert(!routePageAvailable());testMode=false;
   connected.store(false);assert(!routePageAvailable());connected.store(true);
   assert(routePageAvailable());routeChecked=true;continue;
  }
  if(f=="#idle"){
   assert(navState=="LAST"&&!immediate&&!approaching&&distanceText=="--"&&remaining=="--");
   assert(!routePageAvailable());assert(!localMapUsable());render();assert(page==NAVIGATION);
   heldChecked=true;continue;
  }
  parseAscii(reinterpret_cast<const uint8_t*>(f.data()),f.size());
 }
 assert(routeChecked&&heldChecked&&!active&&!routePageAvailable());assert(page==HOME);
 // A CRC-valid body with the LAST bit and live turn data must still be rejected.
 uint8_t body[30]={3,1,2,0,0,0,0,8,50,0,0,0,255,255,255,255,255,255,255,255,255,255,0,0,0,0,0,0,0,0};
 uint32_t crc=bikev3::crc32(body,26);
 for(int i=0;i<4;i++)body[26+i]=uint8_t(crc>>(8*i));
 bikev3::Snapshot decoded;assert(!bikev3::decode(body,30,decoded));
 std::cout<<"PASS: real route page entry/exit, unavailable page skip, timeout/disconnect/test suppression, LAST and IDLE wire snapshots.\n";
}

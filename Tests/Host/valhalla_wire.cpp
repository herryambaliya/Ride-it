#include "BikeDashboard_V3_1_RideFix.ino"
#include <cassert>
#include <fstream>
#include <iostream>
#include <string>
int main(int argc,char**argv){
 assert(argc==2);
 setup();connected.store(true);resetSession();
 std::ifstream in(argv[1]);std::string f;
 while(std::getline(in,f)){
  if(f=="#active"){
   assert(active&&direction=="RB"&&roundShape=="S"&&exitNumber=="2");
   assert(distanceText!="--"&&remaining!="--"&&remainingMinutes>0&&routePageAvailable());
   page=NAVIGATION;render();page=MAP;render();
  }else if(f=="#gps"){
   assert(!active&&!routePageAvailable()&&navState=="GPS");render();
  }else if(f=="#reroute"){
   assert(!active&&!routePageAvailable()&&navState=="REROUTE");render();
  }else if(f=="#idle"){
   assert(!active&&!routePageAvailable()&&navState=="IDLE");render();
  }else if(f=="#idleStreet"){
   assert(streetPageAvailable()&&!contextPageAvailable()&&localMarkerY()==40);
   page=STREET;render();
  }else if(f=="#idleHeartbeat"){
   assert(streetPageAvailable()&&page==STREET);render();
  }else if(f=="#newRoute"){
   assert(!streetPageAvailable()&&routePageAvailable());
  }else if(f=="#context"){
   assert(streetPageAvailable()&&contextPageAvailable()&&localMapUsable());
   page=MAP_CONTEXT;render();page=STREET;render();
  }else if(f=="#mismatched"){
   assert(contextPageAvailable()&&streetPageAvailable()&&!localMapUsable());
   page=NAVIGATION;render();page=MAP_CONTEXT;render();
  }else if(f=="#near"){
   assert(approaching&&!immediate&&distanceText=="--"&&remaining!="--");
   page=NAVIGATION;render();page=MAP_CONTEXT;render();
  }else if(f=="#expire"){
   fakeTime+=7001;
   assert(!contextPageAvailable()&&!streetPageAvailable());
   render();assert(page==NAVIGATION);
  }else if(f=="#cleared"){
   assert(!contextPageAvailable()&&!streetPageAvailable()&&!routePageAvailable());
   page=MAP;stepPage(true);assert(page==SPEED);
   page=SPEED;stepPage(false);assert(page==NAV_MORE);
  }else if(f[0]=='^')parseLocalMap(reinterpret_cast<const uint8_t*>(f.data()),f.size());
  else parseAscii(reinterpret_cast<const uint8_t*>(f.data()),f.size());
 }
 std::cout<<"PASS: Valhalla route, independent streets/context, idle heartbeat, mismatched overlay fallback, expiry, page skipping and route cancellation."<<std::endl;
}

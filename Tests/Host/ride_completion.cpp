#include "BikeDashboard_V3_1_RideFix.ino"
#include <cassert>
#include <fstream>
#include <iostream>
#include <string>
int main(int argc,char**argv){
 assert(argc==2);setup();connected.store(true);resetSession();
 std::ifstream in(argv[1]);std::string f;
 while(std::getline(in,f)){
  if(f=="#held"){
   assert(active&&direction=="RB"&&roundShape=="S"&&exitNumber=="2");
   page=NAVIGATION;render();
   localMap.source=1;localMapReceived=millis();localMap.roads=1;
   localMap.segments[0]={64,40,64,14};assert(localMapUsable());render();
   assert(!routePageAvailable());
   auto old=lastNav;
   routeWatchdog(old+10000);assert(navState=="LAST"&&active&&distanceText=="--"&&lastNav==old&&!localMapUsable());
   routeWatchdog(old+30001);assert(navState=="ROUTE_TIMEOUT"&&!active);
   continue;
  }
  if(f=="#idle"){
   assert(navState=="LAST"&&direction=="RB"&&roundShape=="S"&&exitNumber=="2"&&distanceText=="--"&&!immediate&&!approaching);
   assert(!localMapUsable()&&!routePageAvailable());render();continue;
  }
  parseAscii(reinterpret_cast<const uint8_t*>(f.data()),f.size());
 }
 assert(!active&&!routePageAvailable());
 std::cout<<"PASS: roundabout shape/exit, combined map renderer, LAST and cancellation.\n";
}

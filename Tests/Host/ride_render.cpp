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
  if(f[0]=='#')continue;
  if(f[0]=='~')parseAscii(reinterpret_cast<const uint8_t*>(f.data()),f.size());
  else parseLocalMap(reinterpret_cast<const uint8_t*>(f.data()),f.size());
 }
 assert(active&&approaching&&!immediate&&direction=="R");
 assert(localMap.source==3&&localMapUsable());
 page=NAVIGATION;render();
 for(int i=1;i<=33;i++){
  direction=V3_DIR[i];
  exitNumber=direction=="RB"?"123A":"";
  for(auto d:{"1m","50m","999m","1.2km","9999.9km","--"}){
   distanceText=d;immediate=false;approaching=false;render();
   distanceText="--";approaching=true;render();
   immediate=true;approaching=false;render();
  }
 }
 localMap.source=1;render();
 localMap.source=2;localMap.roads=1;localMap.route=1;localMap.segments[1]={64,31,64,14};v3Preview=true;
 v3Snapshot.count=1;v3Snapshot.x=64;v3Snapshot.y=31;v3Snapshot.segments[0]=localMap.segments[1];
 assert(localMapUsable());render();
 v3Snapshot.segments[0].x2=65;assert(!localMapUsable());render();
 localMap.source=0;v3Preview=false;direction="L";distanceText="--";immediate=false;approaching=true;render();
 fakeTime+=9000;assert(!localMapUsable());
 std::cout<<"PASS: combined screen/large-arrow fallback, all 33 maneuver symbols, distance bounds, NEAR frame, heading-up frame and route match checks.\n";
}

#include <Wire.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SH110X.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <time.h>
#include <sys/time.h>
#include <freertos/FreeRTOS.h>
#include <freertos/queue.h>
#include <atomic>
#include "V3Receiver.h"
#include "LocalMapReceiver.h"

#define W SH110X_WHITE
#define B SH110X_BLACK
#define SERVICE_UUID "12345678-1234-1234-1234-123456789010"
#define CHAR_UUID "12345678-1234-1234-1234-123456789011"
Adafruit_SH1106G display(128,64,&Wire,-1);
std::atomic<bool> connected(false), resetLink(false);
std::atomic<uint32_t> generation(0);
struct Packet { char text[128]; uint32_t generation; uint8_t len; };
bikev3::Receiver v3Receiver;
bikev3::Snapshot v3Snapshot;
localmap::Receiver localMapReceiver;
localmap::Frame localMap;
uint32_t localMapReceived=0;
String mapStatusCode="UPDATE";
bool v3Preview=false, v3Live=false;
QueueHandle_t packets;
enum Page { HOME, NAVIGATION, NAV_DETAILS, NAV_MORE, MAP, MAP_CONTEXT, STREET, SPEED, TRIP, CONNECTION, SYSTEM, COUNT };
int page=HOME, battery=-1;
bool charging=false, clockSynced=false, active=false, linkSeen=false;
bool routeEngaged=false, autoNav=true, testMode=false, rideSeen=false, tripSeen=false, statsSeen=false;
int contrast=127, theme=0, speedKph=-1, course=-1, average=-1, maximum=-1;
long tripMeters=0, tripSeconds=0;
uint32_t lastGps=0,lastTrip=0,lastStats=0,lastCompass=0;
int compassDeg=-1; String compassRef="-";
const uint32_t GPS_TIMEOUT=6500,TRIP_TIMEOUT=12000;
// GPIO27 and GPIO32 are reserved; no extra buttons are needed for this release.
String direction="", distanceText="--", eta="--:--", remaining="--", navState="IDLE", compassTarget="-";
String revision="",exitNumber="",roundShape="",circulation="",roadName="",nextDir="",laneInfo="";
int remainingMinutes=-1; bool immediate=false,approaching=false;
uint32_t lastLink=0,lastNav=0,lastDraw=0,boot=0,rx=0;
const uint32_t LINK_TIMEOUT=15000, NAV_TIMEOUT=18000;
struct Button { int pin; bool raw=true,stable=true,held=false; uint32_t changed=0,pressed=0; };
Button prev{25}, next{26};

void center(String s,int y,int size=1){display.setTextSize(size);display.setCursor(max(0,(128-(int)s.length()*6*size)/2),y);display.print(s);}
void textAt(int x,int y,String s,int size=1){display.setTextSize(size);display.setCursor(x,y);display.print(s);}
void bt(int x,int y){display.drawLine(x+4,y,x+4,y+8,W);display.drawLine(x+4,y,x+8,y+3,W);display.drawLine(x+8,y+3,x,y+7,W);display.drawLine(x,y+1,x+8,y+5,W);display.drawLine(x+8,y+5,x+4,y+8,W);}
void header(String s){textAt(1,1,testMode?String("TEST ")+s:s);if(connected.load()&&linkSeen){bt(79,0);if(battery>=0){display.drawRect(91,1,11,7,W);display.drawFastVLine(102,3,3,W);display.fillRect(93,3,battery*7/100,3,W);textAt(104,1,String(battery));}}else textAt(91,1,connected.load()?"WAIT":"OFF");display.drawFastHLine(0,11,128,W);}
bool routePageAvailable();
bool streetPageAvailable();
bool contextPageAvailable();
bool pageAvailable(int p){return p==MAP?routePageAvailable():p==MAP_CONTEXT?contextPageAvailable():true;}
void dots(){int count=0,j=0;for(int i=0;i<COUNT;i++)if(pageAvailable(i))count++;for(int i=0;i<COUNT;i++){if(!pageAvailable(i))continue;int x=64-(count-1)*4+j*8;if(i==page)display.fillCircle(x,61,2,W);else display.drawCircle(x,61,2,W);j++;}}
void clearDetails(){v3Preview=false;revision="";exitNumber="";roundShape="";circulation="";roadName="";nextDir="";laneInfo="";remainingMinutes=-1;immediate=false;approaching=false;eta="--:--";remaining="--";}
void clearNav(String state){localMap=localmap::Frame{};localMapReceived=0;clearDetails();active=false;direction="";distanceText="--";eta="--:--";remaining="--";compassTarget="-";navState=state;}
void clearRide(){compassDeg=-1;compassRef="-";speedKph=course=average=maximum=-1;tripMeters=tripSeconds=0;rideSeen=tripSeen=statsSeen=false;}
void resetSession(){mapStatusCode="UPDATE";localMapReceiver.clear();localMap=localmap::Frame{};localMapReceived=0;v3Receiver.clear();v3Live=false;battery=-1;charging=false;linkSeen=false;testMode=false;routeEngaged=false;clearRide();clearNav("IDLE");}
bool uintRange(String s,long maxValue);
bool optionalRange(String s,long maxValue){return s=="-"||uintRange(s,maxValue);}
int optionalInt(String s){return s=="-"?-1:s.toInt();}
bool digits(String s){if(!s.length())return false;for(unsigned i=0;i<s.length();i++)if(s[i]<'0'||s[i]>'9')return false;return true;}
bool uintRange(String s,long maxValue){return s.length()<=7 && digits(s) && s.toInt()<=maxValue;}
String meters(long m){if(m<1000)return String(m)+"m";return String(m/1000.0,1)+"km";}
bool validEta(String s){return s=="--:--"||(s.length()==5&&s[2]==':'&&digits(s.substring(0,2))&&digits(s.substring(3))&&s.substring(0,2).toInt()<24&&s.substring(3).toInt()<60);}
String canonical(String s){if(s=="LEFT")return "L";if(s=="RIGHT")return "R";if(s=="STRAIGHT")return "S";if(s=="U-TURN")return "U";return s;}
bool validDir(String s){return s=="L"||s=="R"||s=="S"||s=="U"||s=="SL"||s=="SR"||s=="KL"||s=="KR"||s=="RB"||s=="M"||s=="D"||s=="EL"||s=="ER"||s=="C"||s=="HL"||s=="HR"||s=="UL"||s=="UR"||s=="FL"||s=="FR"||s=="ML"||s=="MR"||s=="RL"||s=="RR"||s=="EX"||s=="RP"||s=="FO"||s=="UP"||s=="SV"||s=="FB"||s=="FT"||s=="DL"||s=="DR";}
bool validDistance(String s){if(s.length()>9)return false;bool km=s.endsWith("km");if(!km&&!s.endsWith("m"))return false;String n=s.substring(0,s.length()-(km?2:1));int dot=n.indexOf('.');return dot<0?digits(n):(digits(n.substring(0,dot))&&digits(n.substring(dot+1)));}
void engageRoute(){bool entering=!routeEngaged;routeEngaged=true;if(entering&&autoNav)page=NAVIGATION;}
void setNav(String d,String dist,String arrival,String rem,bool last=false){engageRoute();direction=d;distanceText=dist;eta=arrival;remaining=rem;active=true;navState=last?"LAST":"ACTIVE";lastNav=millis();}
bool validHeading(String h){return h=="-"||h=="N"||h=="NE"||h=="E"||h=="SE"||h=="S"||h=="SW"||h=="W"||h=="NW";}
bool validState(String v){return v=="IDLE"||v=="REROUTE"||v=="ARRIVED"||v=="UNKNOWN"||v=="GPS"||v=="START"||v=="WAIT"||v=="STALE"||v=="SOURCE";}
void setState(String state){
 bool ending=routeEngaged||navState=="ARRIVED";
 bool changed=navState!=state;
 // Street-only data belongs to the independent phone GPS stream, not the route.
 bool preserveStreet=!testMode&&(localMap.source==1||localMap.source==3);
 localmap::Frame oldStreet=preserveStreet?localMap:localmap::Frame{};
 uint32_t oldStreetAt=localMapReceived;
 clearNav(state);
 if(preserveStreet){localMap=oldStreet;localMapReceived=oldStreetAt;}
 lastNav=millis();
 if(state=="IDLE"||state=="ARRIVED"){
  routeEngaged=false;
  if(state=="IDLE"&&ending&&(page==NAVIGATION||page==NAV_DETAILS||page==NAV_MORE||page==MAP||page==MAP_CONTEXT))page=HOME;
 }else if(state!="SOURCE"&&state!="UNKNOWN")engageRoute();
 if(changed)Serial.println(String("NAV STATE: ")+state);
}
bool validRevision(String r){
 if(r.length()!=2)return false;
 for(int i=0;i<2;i++)if(!((r[i]>='0'&&r[i]<='9')||(r[i]>='A'&&r[i]<='Z')))return false;
 return true;
}
bool validExit(String v){
 if(v.length()<1||v.length()>4||v[0]<'1'||v[0]>'9')return false;
 int count=0;for(unsigned i=0;i<v.length();i++){char c=v[i];if(c>='0'&&c<='9'){if(++count>3)return false;}else if(i!=v.length()-1||c<'A'||c>'Z')return false;}
 return true;
}
bool validDetailText(String v){
 if(v.length()<1||v.length()>13)return false;
 for(unsigned i=0;i<v.length();i++)if(v[i]<32||v[i]>126||v[i]=='|')return false;
 return true;
}
bool isMeta(String p){return p=="EX2"||p=="RS2"||p=="RC2"||p=="ET2"||p=="RD2"||p=="RT2"||p=="RN2"||p=="NX2"||p=="LN2";}
bool applyMeta(String p,String r,String value){
 if(!active||revision==""||r!=revision)return false;
 if(p=="EX2"&&(direction=="RB"||direction=="EX"||direction=="EL"||direction=="ER"||direction=="RP"||direction=="RL"||direction=="RR")&&validExit(value))exitNumber=value;
 else if(p=="RS2"&&direction=="RB"&&(value=="L"||value=="R"||value=="S"||value=="SL"||value=="SR"||value=="HL"||value=="HR"||value=="U"))roundShape=value;
 else if(p=="RC2"&&direction=="RB"&&(value=="CW"||value=="CCW"))circulation=value;
 else if(p=="ET2"&&value.length()==4){
  String a=value=="----"?"--:--":value.substring(0,2)+":"+value.substring(2);
  if(!validEta(a))return false;
  eta=a;
 }
 else if(navState=="LAST")return false;
 else if(p=="RD2"&&uintRange(value,9999999))remaining=meters(value.toInt());
 else if(p=="RT2"&&uintRange(value,99999))remainingMinutes=value.toInt();
 else if(p=="RN2"&&validDetailText(value))roadName=value;
 else if(p=="LN2"&&validDetailText(value))laneInfo=value;
 else if(p=="NX2"&&validDir(value))nextDir=value;
 else return false;
 return true;
}
void parse(String s){s.trim();String f[5];int count=0,start=0;for(unsigned i=0;i<=s.length();i++){if(i==s.length()||s[i]=='|'){if(count>=5)return;f[count++]=s.substring(start,i);start=i+1;}}
 if(f[0]=="PING"&&count==1){}
 else if(f[0]=="TIME"&&count==2&&digits(f[1])&&f[1].length()==10){long long e=strtoll(f[1].c_str(),nullptr,10);if(e<1704067200LL||e>4102444800LL)return;timeval tv={(time_t)e,0};if(settimeofday(&tv,nullptr)!=0)return;clockSynced=true;}
 else if(f[0]=="BAT"&&count==3&&digits(f[1])&&f[1].length()<=3&&f[1].toInt()<=100&&(f[2]=="0"||f[2]=="1")){battery=f[1].toInt();charging=f[2]=="1";}
 else if(f[0]=="MSTAT"&&count==2&&(f[1]=="OFF"||f[1]=="GPS"||f[1]=="REGION"||f[1]=="ROADS"||f[1]=="READ"||f[1]=="READY"||f[1]=="UPDATE")){mapStatusCode=f[1];}
 else if(f[0]=="GPS"&&count==3&&optionalRange(f[1],250)&&optionalRange(f[2],359)){speedKph=optionalInt(f[1]);course=optionalInt(f[2]);if(speedKph<7)course=-1;rideSeen=true;lastGps=millis();}
 else if(f[0]=="TRP"&&count==3&&uintRange(f[1],9999999)&&uintRange(f[2],999999)){tripMeters=f[1].toInt();tripSeconds=f[2].toInt();tripSeen=true;lastTrip=millis();}
 else if(f[0]=="STAT"&&count==3&&optionalRange(f[1],250)&&optionalRange(f[2],250)){average=optionalInt(f[1]);maximum=optionalInt(f[2]);statsSeen=true;lastStats=millis();}
 else if(f[0]=="CFG"&&count==4&&uintRange(f[1],127)&&f[1].toInt()>=16&&(f[2]=="0"||f[2]=="1")&&(f[3]=="0"||f[3]=="1")){int c=f[1].toInt();if(c!=contrast){contrast=c;display.setContrast(contrast);}autoNav=f[2]=="1";theme=f[3].toInt();}
 else if(f[0]=="TEST"&&count==2&&(f[1]=="0"||f[1]=="1")){bool t=f[1]=="1";if(t!=testMode){testMode=t;routeEngaged=false;clearRide();clearNav("IDLE");}}
 else if(f[0]=="CMP"&&count==3&&((f[1]=="-"&&f[2]=="-")||((f[1]=="M"||f[1]=="T")&&uintRange(f[2],359)))){
  compassRef=f[1];compassDeg=optionalInt(f[2]);lastCompass=millis();
 }
 else if(f[0]=="N2"&&count==5&&validRevision(f[1])&&validDir(f[2])&&
    (uintRange(f[3],9999999)||f[3]=="-")&&(f[4]=="F"||(f[4]=="L"&&f[3]!="-")||(f[4]=="I"&&f[3]=="0"))){
  bool last=f[4]=="L";
  if(revision!=f[1]||!active||direction!=f[2]||(navState=="LAST")!=last)clearDetails();
  v3Preview=false;
  revision=f[1];immediate=f[4]=="I";
  setNav(f[2],f[3]=="-"?String("--"):meters(f[3].toInt()),eta,remaining,last);
 }
 else if(isMeta(f[0])&&count==3){
  if(!applyMeta(f[0],f[1],f[2])){Serial.println("Ignored detail: "+s);return;}
 }
 else if((f[0]=="NAV"||f[0]=="LAST")&&count==4&&validDir(f[1])&&
     (uintRange(f[2],9999999)||(f[0]=="NAV"&&f[2]=="-"))&&f[3].length()==4){
  String a=f[3]=="----"?"--:--":f[3].substring(0,2)+":"+f[3].substring(2);
  if(!validEta(a)){Serial.println("Rejected ETA: "+s);return;}
  clearDetails();setNav(f[1],f[2]=="-"?String("--"):meters(f[2].toInt()),a,"--",f[0]=="LAST");
 }
 else if(f[0]=="HEAD"&&count==2&&validHeading(f[1])){setState("HEAD");engageRoute();compassTarget=f[1];lastNav=millis();}
 else if(f[0]=="REM"&&count==2&&active&&revision==""&&digits(f[1])&&f[1].length()<=7){remaining=meters(f[1].toInt());}
 else if(f[0]=="STATE"&&count==2&&validState(f[1])){setState(f[1]);}
 else if(count==4&&validDir(canonical(f[0]))&&validDistance(f[1])&&validEta(f[3])){clearDetails();setNav(canonical(f[0]),f[1],f[3],validDistance(f[2])?f[2]:"--");}
 else {Serial.println("Rejected: "+s);return;}
 lastLink=millis();linkSeen=true;rx++;Serial.println("Accepted: "+s);
}
// V3 data replaces the complete navigation view only after all fragments and
// the CRC/field checks pass. No per-field updates from incomplete snapshots.
const char* V3_DIR[]={"","L","R","S","U","SL","SR","KL","KR","RB","M","D","EL","ER","C","HL","HR","UL","UR","FL","FR","ML","MR","RL","RR","EX","RP","FO","UP","SV","FB","FT","DL","DR"};
const char* V3_STATE[]={"IDLE","ACTIVE","REROUTE","GPS","ARRIVED","WAIT","STALE","SOURCE","HEAD"};
const char* V3_HEADING[]={"-","N","NE","E","SE","S","SW","W","NW"};
void applyV3(const bikev3::Snapshot &v){
 v3Live=true;
 bool synthetic=(v.flags&1)!=0;
 if(synthetic!=testMode){testMode=synthetic;routeEngaged=false;clearRide();clearNav("IDLE");}
 if(v.state==bikev3::ACTIVE){
  if((navState!="ACTIVE"||direction!=V3_DIR[v.maneuver]||exitNumber!=String(v.exit))&&
      localMap.source!=1&&localMap.source!=3){
   localMap=localmap::Frame{};localMapReceived=0;
  }
  clearDetails();
  String arrival="--:--";
  if(v.eta>=0&&v.eta<1440){int h=v.eta/60,m=v.eta%60;char tmp[6]={char('0'+h/10),char('0'+h%10),':',char('0'+m/10),char('0'+m%10),0};arrival=String(tmp);}
  setNav(V3_DIR[v.maneuver],v.turn<0?String("--"):meters(v.turn),arrival,v.remaining<0?String("--"):meters(v.remaining),(v.flags&8)!=0);
  remainingMinutes=v.seconds<0?-1:(v.seconds+59)/60;
  roadName=v.road;laneInfo=v.lane;exitNumber=v.exit;nextDir=V3_DIR[v.next];roundShape=V3_DIR[v.shape];
  circulation=v.circulation==1?"CW":v.circulation==2?"CCW":"";
  immediate=(v.flags&2)!=0;approaching=(v.flags&4)!=0;
  v3Snapshot=v;v3Preview=v.count>0;
 }else if(v.state==bikev3::HEAD){
  setState("HEAD");engageRoute();compassTarget=V3_HEADING[v.heading];lastNav=millis();
 }else setState(V3_STATE[v.state]);
 lastLink=millis();linkSeen=true;rx++;Serial.println(String("V3 SNAPSHOT COMMITTED: ")+V3_STATE[v.state]+String(" ")+V3_DIR[v.maneuver]+String(" distance=")+String(v.turn)+String(" NEAR=")+String(int(approaching))+String(" HELD=")+String(int((v.flags&8)!=0))+String(" TEST=")+String(int(synthetic)));
}
void parseLocalMap(const uint8_t* data,size_t len){
 localmap::Frame f;
 auto result=localMapReceiver.receive(data,len,millis(),f);
 if(result==localmap::Receiver::COMMITTED){
  localMap=f;localMapReceived=millis();
  Serial.println(String("LOCAL MAP COMMITTED: roads=")+String(f.roads)+String(" route=")+String(f.route));
 }
}
void parseAscii(const uint8_t* data,size_t len){
 bikev3::Snapshot fresh;
 auto result=v3Receiver.receiveAscii(data,len,millis(),fresh);
 if(result==bikev3::Receiver::COMMITTED)applyV3(fresh);
 else if(result==bikev3::Receiver::REJECTED)Serial.println(String("V301 ASCII fragment rejected: len=")+String((int)len));
}
void parseBinary(const uint8_t* data,size_t len){
 bikev3::Snapshot fresh;
 auto result=v3Receiver.receive(data,len,millis(),fresh);
 if(result==bikev3::Receiver::COMMITTED)applyV3(fresh);
 else if(result==bikev3::Receiver::REJECTED)Serial.println("V3 fragment rejected");
}
class ServerCB:public BLEServerCallbacks{void onConnect(BLEServer*) override{generation.fetch_add(1);resetLink.store(true);connected.store(true);}void onDisconnect(BLEServer*) override{connected.store(false);generation.fetch_add(1);resetLink.store(true);BLEDevice::startAdvertising();}};
class DataCB:public BLECharacteristicCallbacks{void onWrite(BLECharacteristic* c) override{auto v=c->getValue();if(v.length()==0||v.length()>=128)return;Packet p{};p.generation=generation.load();p.len=uint8_t(v.length());memcpy(p.text,v.c_str(),v.length());if(xQueueSend(packets,&p,0)!=pdTRUE)Serial.println("RX queue full");}};
bool routePageAvailable(){
 if(!connected.load()||!linkSeen||!active||!v3Live||!v3Preview||testMode||navState!="ACTIVE"||uint32_t(millis()-lastNav)>9000)return false;
 for(uint8_t i=0;i<v3Snapshot.count;i++){const auto &s=v3Snapshot.segments[i];if(s.x1!=s.x2||s.y1!=s.y2)return true;}
 return false;
}
// Source 2 is the coherent route+roads frame. Its first visible route segment
// originates at the projected marker (64,31 north-up or 64,40 course-up).
// If this cannot be verified, do not show a position for that frame.
int localMarkerY(){
 if(localMap.source==1)return 31;
 if(localMap.source==3)return 40;
 if(localMap.source==2&&localMap.route>0){
  const auto &s=localMap.segments[localMap.roads];
  if(s.x1==64&&(s.y1==31||s.y1==40))return s.y1;
 }
 return -1;
}
bool streetPageAvailable(){
 if(!connected.load()||!linkSeen||testMode||localMap.roads==0||localMarkerY()<0||uint32_t(millis()-localMapReceived)>7000)return false;
 if(localMap.source==1||localMap.source==3)return true;
 return localMap.source==2&&navState=="ACTIVE"&&active&&uint32_t(millis()-lastNav)<=9000;
}
// Dedicated map frame is self-contained, not paired with a newer turn arrow.
// A route transition clears the old frame; stale maps expire. Never use
// this page as evidence of the current maneuver or distance.
bool contextPageAvailable(){return streetPageAvailable()&&localMap.source==2&&localMap.route>0&&routePageAvailable();}
void stepPage(bool forward){do{page=(page+(forward?1:COUNT-1))%COUNT;}while(!pageAvailable(page));}
void button(Button &b,bool forward){uint32_t n=millis();bool r=digitalRead(b.pin);if(r!=b.raw){b.raw=r;b.changed=n;}if(n-b.changed>=40&&r!=b.stable){b.stable=r;if(!r){b.pressed=n;b.held=false;}else if(!b.held){stepPage(forward);}}if(!b.stable&&!b.held&&n-b.pressed>=800){b.held=true;page=forward?NAVIGATION:HOME;}}
// Glanceable navigation graphic, left region x=1..60, y=13..62.
// Use neutral U-turn/roundabout symbols rather than inventing a turn side or exit.
void thick(int x,int y,int a,int b){for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++)display.drawLine(x+i,y+j,a+i,b+j,W);}
void arrow(String d){
 if(d=="L"||d=="R"){
  bool left=d=="L";int tip=left?1:60,base=left?19:42;
  display.fillRect(26,28,9,33,W);
  display.fillRect(left?19:30,28,left?12:13,9,W);
  display.fillTriangle(tip,32,base,17,base,47,W);
 }else if(d=="SL"||d=="SR"){
  bool left=d=="SL";int x=left?9:52;
  thick(30,57,30,44);thick(30,44,x,23);
  if(left)display.fillTriangle(2,13,4,38,26,16,W);
  else display.fillTriangle(59,13,35,16,57,38,W);
 }else if(d=="KL"||d=="KR"||d=="EL"||d=="ER"||d=="FL"||d=="FR"||d=="ML"||d=="MR"||d=="RL"||d=="RR"){
  bool left=d=="KL"||d=="EL"||d=="FL"||d=="ML"||d=="RL";int x=left?12:49,other=left?49:12;
  // Secondary branch is thin: chosen branch is the bold path.
  display.drawLine(30,56,other,34,W);display.drawLine(other,34,other,15,W);
  thick(30,57,x,36);thick(x,36,x,28);
  display.fillTriangle(x,13,x-11,32,x+11,32,W);
 }else if(d=="HL"||d=="HR"){
  bool left=d=="HL";int x=left?12:49,side=left?46:15;
  thick(side,57,side,22);thick(side,22,x,46);
  if(left)display.fillTriangle(6,54,6,32,27,54,W);
  else display.fillTriangle(55,54,34,54,55,32,W);
 }else if(d=="UL"||d=="UR"){
  bool left=d=="UL";int a=left?47:14,b=left?14:47;
  thick(a,58,a,20);thick(a,20,b,20);thick(b,20,b,45);
  display.fillTriangle(b,58,b-10,40,b+10,40,W);
 }else if(d=="S"){
  display.fillRect(26,30,9,31,W);display.fillTriangle(30,13,8,36,52,36,W);
 }else if(d=="U"){
  display.drawCircle(30,37,22,W);display.drawCircle(30,37,21,W);textAt(21,25,"U",3);
 }else if(d=="RB"){
  display.drawCircle(30,37,18,W);display.drawCircle(30,37,17,W);
  display.drawFastVLine(30,55,7,W);
  // Explicit or geometry-derived exit shape: draw only the selected branch, not imaginary exits.
  if(roundShape=="S"){display.drawFastVLine(30,15,7,W);display.fillTriangle(30,12,25,20,35,20,W);}
  else if(roundShape=="L"){display.drawFastHLine(6,37,7,W);display.fillTriangle(3,37,11,32,11,42,W);}
  else if(roundShape=="R"){display.drawFastHLine(47,37,7,W);display.fillTriangle(57,37,49,32,49,42,W);}
  else if(roundShape=="SL"){display.drawLine(18,25,9,16,W);display.fillTriangle(6,13,8,23,16,15,W);}
  else if(roundShape=="SR"){display.drawLine(42,25,51,16,W);display.fillTriangle(54,13,44,15,52,23,W);}
  else if(roundShape=="HL"){display.drawLine(18,49,9,58,W);display.fillTriangle(6,61,8,51,16,59,W);}
  else if(roundShape=="HR"){display.drawLine(42,49,51,58,W);display.fillTriangle(54,61,44,59,52,51,W);}
  else if(roundShape=="U"){display.drawFastVLine(23,52,6,W);display.fillTriangle(23,62,18,55,28,55,W);}
  String t=exitNumber!=""?exitNumber:(roundShape!=""?roundShape:String("RB"));
  int size=t.length()<=2?2:1;
  textAt(30-(int)t.length()*6*size/2,37-4*size,t,size);
  if(circulation!=""&&roundShape!="HR"&&roundShape!="HL"&&roundShape!="U")textAt(38,55,circulation);
 }else if(d=="M"||d=="C"||d=="EX"||d=="RP"||d=="FO"||d=="UP"||d=="SV"||d=="FB"||d=="FT"){
  // No inferred side or straight-ahead instruction for a generic merge/continue.
  display.drawCircle(30,37,22,W);display.drawCircle(30,37,21,W);int size=d.length()==1?3:2;textAt(30-(int)d.length()*6*size/2,37-4*size,d,size);
 }else if(d=="D"||d=="DL"||d=="DR"){
  display.fillRect(13,14,5,47,W);display.fillTriangle(18,14,57,27,18,40,W);
 }
}
String label(String d){if(d=="L")return "TURN LEFT";
 if(d=="R")return "TURN RIGHT";
 if(d=="EL")return "EXIT LEFT";
 if(d=="ER")return "EXIT RIGHT";
 if(d=="S")return "STRAIGHT";
 if(d=="C")return "CONTINUE";
 if(d=="U")return "U-TURN";
 if(d=="SL")return "SLIGHT LEFT";
 if(d=="SR")return "SLIGHT RIGHT";
 if(d=="KL")return "KEEP LEFT";
 if(d=="KR")return "KEEP RIGHT";
 if(d=="RB")return "ROUNDABOUT";
 if(d=="M")return "MERGE";
 if(d=="HL")return "SHARP LEFT";
 if(d=="HR")return "SHARP RIGHT";
if(d=="UL")return "LEFT U-TURN";
 if(d=="UR")return "RIGHT U-TURN";
if(d=="FL")return "FORK LEFT";
 if(d=="FR")return "FORK RIGHT";
if(d=="ML")return "MERGE LEFT";
 if(d=="MR")return "MERGE RIGHT";
if(d=="RL")return "RAMP LEFT";
 if(d=="RR")return "RAMP RIGHT";
if(d=="EX")return "HIGHWAY EXIT";
 if(d=="RP")return "TAKE RAMP";
if(d=="FO")return "FLYOVER";
 if(d=="UP")return "UNDERPASS";
 if(d=="SV")return "SERVICE ROAD";
if(d=="FB")return "FERRY";
 if(d=="FT")return "TRAIN FERRY";
if(d=="DL")return "DEST LEFT";
 if(d=="DR")return "DEST RIGHT";
 return "DESTINATION";}
String speedText(){return rideSeen&&speedKph>=0?String(speedKph):"--";}
String courseText(){if(!rideSeen||course<0)return "--";const char* dirs[]={"N","NE","E","SE","S","SW","W","NW"};return String(dirs[((course+22)/45)%8])+" "+String(course)+"deg";}
String tripTime(){if(!tripSeen)return "--";return String(tripSeconds/3600)+"h "+String((tripSeconds/60)%60)+"m";}
String statText(int value){return statsSeen&&value>=0?String(value):"--";}
void clockStrings(char* t,char* date){if(clockSynced){time_t now=time(nullptr);tm local;localtime_r(&now,&local);strftime(t,8,"%H:%M",&local);strftime(date,24,"%a, %d %b %Y",&local);}}
// Center a classic Adafruit GFX font within the right-hand 64px region.
void rightCenter(String s,int y,int size){textAt(64+max(0,(64-(int)s.length()*6*size)/2),y,s,size);}
void drawNavigation(){
 String title=direction=="RB"&&roundShape!=""?String("RB ")+label(roundShape):label(direction);
 if(navState=="LAST")title=String("LAST ")+title;
 else if(distanceText=="--")title=String("NEXT ")+title;
 if(testMode)title=String("TEST ")+title;
 if(title.length()>21)title=String(testMode?"TEST ":"")+(navState=="LAST"?"LAST ":"NEXT ")+direction;
 center(title,1);display.drawFastHLine(0,11,128,W);
 arrow(direction);
 if(exitNumber!="")rightCenter(String("EXIT ")+exitNumber,13,1);
 else if(direction=="RB"&&roundShape=="")rightCenter("SEE MAP",13,1);
 else if(navState=="LAST")rightCenter("LAST",13,1);
 if(navState=="LAST"){rightCenter("LAST",25,2);rightCenter("CHECK MAP",48,1);return;}
 if(immediate){rightCenter("NOW",26,3);return;}
 if(approaching){rightCenter("NEAR",25,2);rightCenter("WATCH TURN",48,1);return;}
 if(distanceText=="--"){
  rightCenter("--",23,3);rightCenter("DIST --",49,1);return;
 }
 String unit=distanceText.endsWith("km")?"km":"m";
 String number=distanceText.substring(0,distanceText.length()-unit.length());
 // 3-character values use 24px glyph cells; longer values scale to fit.
 int size=number.length()<=3?3:number.length()<=5?2:1;
 rightCenter(number,24+(3-size)*4,size);rightCenter(unit,48,2);
}
void navStatus(){
 if(!connected.load()||!linkSeen){center(connected.load()?"DATA LINK LOST":"PHONE OFFLINE",25);center("Check phone service",39);return;}
 if(navState=="HEAD"){
  center(compassTarget=="-"?"HEAD":compassTarget,17,3);
  if(rideSeen&&course>=0){center("GPS COURSE",41);center(courseText(),51);}
  else if(compassDeg>=0){
   const char* dirs[]={"N","NE","E","SE","S","SW","W","NW"};
   center(compassRef=="T"?"PHONE TRUE":"PHONE MAG",41);
   center(String(dirs[((compassDeg+22)/45)%8])+" "+String(compassDeg)+"deg",51);
  }else{center("PHONE --",41);center("Check compass",51);}
  return;
 }
 String a="NO ACTIVE ROUTE",b="Start navigation";
 if(navState=="REROUTE"){a="REROUTING";b="Calculating route";}
 else if(navState=="ARRIVED"){a="YOU ARRIVED";b="Journey completed";}
 else if(navState=="START"){a="STARTING ROUTE";b="Waiting for route";}
 else if(navState=="WAIT"){a="NEXT INSTRUCTION";b="Waiting for route";}
 else if(navState=="STALE"){a="MAP UPDATE LATE";b="Check navigation";}
 else if(navState=="SOURCE"){a="NAV SOURCE LOST";b="Check phone access";}
 else if(navState=="ROUTE_TIMEOUT"){a="ROUTE DATA LOST";b="BLE link still up";}
 else if(navState=="UNKNOWN"){a="DATA UNAVAILABLE";b="Check your phone";}
 else if(navState=="GPS"){a="WAITING FOR GPS";b="Acquiring location";}
 center(a,25);center(b,39);dots();
}
// A schematic is a maneuver icon, NOT a map or evidence of road geometry.
bool localMapUsable(){
 if(!active||navState=="LAST"||!connected.load()||!linkSeen||testMode||localMap.source==0||uint32_t(millis()-localMapReceived)>7000)return false;
 if(localMap.source==1||localMap.source==3)return !v3Preview; // Google context only, no route highlight
 if(!v3Preview||localMap.route!=v3Snapshot.count)return false;
 for(uint8_t i=0;i<localMap.route;i++){
  const auto &a=localMap.segments[localMap.roads+i],&b=v3Snapshot.segments[i];
  if(a.x1!=b.x1||a.y1!=b.y1||a.x2!=b.x2||a.y2!=b.y2)return false;
 }
 return true;
}
void drawLocalRoadView(){
 // North-up. Roads are thin OSM geometry; only an authoritative OsmAnd route
 // is highlighted; a Google maneuver never implies a geometric route.
 String turn=direction;
 if(exitNumber!="")turn=String("EX")+exitNumber;
 textAt(1,1,(turn.substring(0,7)+String(" ")+(immediate?String("NOW"):approaching?String("NEAR"):distanceText)).substring(0,15));
 textAt(95,1,localMap.source==3?"UP":"N UP");
 display.drawFastHLine(0,11,128,W);
 for(uint8_t i=0;i<localMap.roads;i++){
  auto s=localMap.segments[i];display.drawLine(s.x1,s.y1,s.x2,s.y2,W);
 }
 if(localMap.source==2)for(uint8_t i=0;i<localMap.route;i++){
  auto s=localMap.segments[localMap.roads+i];
  // thicken within the map viewport rather than paint over text.
  display.drawLine(s.x1,s.y1,s.x2,s.y2,W);
  display.drawLine(s.x1,(s.y1<47?s.y1+1:47),s.x2,(s.y2<47?s.y2+1:47),W);
  display.drawLine((s.x1<127?s.x1+1:127),s.y1,(s.x2<127?s.x2+1:127),s.y2,W);
 }
 int my=localMap.source==3?40:31;
 display.fillCircle(64,my,3,B);display.fillCircle(64,my,2,W);
 textAt(1,48,localMap.source==2?"OSM ROUTE":"OSM ROADS  NO ROUTE");
 textAt(1,56,"(c) OpenStreetMap");
}
void compactArrow(String d){
 // Distinct small glyphs without pretending generic maneuvers have a side.
 bool left=d=="L"||d=="SL"||d=="KL"||d=="HL"||d=="EL"||d=="FL"||d=="ML"||d=="RL";
 bool right=d=="R"||d=="SR"||d=="KR"||d=="HR"||d=="ER"||d=="FR"||d=="MR"||d=="RR";
 if(left||right){
  int end=left?2:24,base=left?9:17;
  display.fillRect(11,8,3,10,W);
  if(d=="SL"||d=="SR"||d=="KL"||d=="KR"||d=="FL"||d=="FR"||d=="ML"||d=="MR"||d=="RL"||d=="RR"){
   display.drawLine(12,10,left?6:19,4,W);display.drawLine(13,10,left?7:20,4,W);
   display.fillTriangle(end,1,left?2:24,9,left?11:15,1,W);
  }else{
   display.fillRect(left?8:12,6,left?6:7,3,W);
   display.fillTriangle(end,7,base,2,base,12,W);
  }
 }else if(d=="S"){
  display.fillRect(11,7,3,11,W);display.fillTriangle(12,1,5,9,19,9,W);
 }else if(d=="RB"){
  if(roundShape=="S"||roundShape=="L"||roundShape=="R"||roundShape=="SL"||roundShape=="SR"||roundShape=="HL"||roundShape=="HR"){
   compactArrow(roundShape);
  }else{
   textAt(1,0,"RB");
   textAt(1,9,exitNumber!=""?exitNumber.substring(0,4):roundShape=="U"?String("U"):String("MAP"));
  }
 }else{
  // U-turn, generic merge, arrival, ramps: retain precise maneuver code.
  textAt(1,2,d.substring(0,2),2);
 }
}
void drawCombinedNavigation(){
 bool roads=localMapUsable();
 bool routeOnly=!roads&&routePageAvailable();
 if(!roads&&!routeOnly){drawNavigation();return;}
 compactArrow(direction);
 String dist=immediate?String("NOW"):approaching?String("NEAR"):distanceText;
 if(dist=="--")dist="DIST --";
 textAt(28,1,dist.substring(0,10),dist.length()<=5?2:1);
 bool routeUp=v3Preview&&v3Snapshot.y==40;
 bool headingUp=roads&&localMap.source==3;
 bool authoritative=routeOnly||(roads&&localMap.source==2);
 textAt(96,0,testMode?"TEST":authoritative?"ROUTE":"ROADS");
 if(direction=="RB"&&exitNumber!="")textAt(96,9,exitNumber.length()<=3?String("#")+exitNumber:exitNumber);
 else if(direction=="RB")textAt(96,9,roundShape==""?"MAP":"RB");
 else textAt(96,9,routeUp?"R UP":headingUp?"UP":"N UP");
 display.drawFastHLine(0,19,128,W);
 // y=14..47 packet viewport -> y=20..53 screen viewport.
 if(roads){
  for(uint8_t i=0;i<localMap.roads;i++){
   const auto &s=localMap.segments[i];display.drawLine(s.x1,s.y1+6,s.x2,s.y2+6,W);
  }
  if(localMap.source==2)for(uint8_t i=0;i<localMap.route;i++){
   const auto &s=localMap.segments[localMap.roads+i];
   display.drawLine(s.x1,s.y1+6,s.x2,s.y2+6,W);
   display.drawLine(s.x1,(s.y1<47?s.y1+7:53),s.x2,(s.y2<47?s.y2+7:53),W);
   display.drawLine((s.x1<127?s.x1+1:127),s.y1+6,(s.x2<127?s.x2+1:127),s.y2+6,W);
  }
 }else{
  for(uint8_t i=0;i<v3Snapshot.count;i++){
   const auto &s=v3Snapshot.segments[i];display.drawLine(s.x1,s.y1+6,s.x2,s.y2+6,W);
   display.drawLine(s.x1,(s.y1<47?s.y1+7:53),s.x2,(s.y2<47?s.y2+7:53),W);
  }
 }
 int mx=v3Preview?v3Snapshot.x:64, my=v3Preview?v3Snapshot.y+6:(headingUp?46:37);
 // Marker uses measured position. Heading-up triangle only when course exists.
 if(headingUp){display.fillCircle(mx,my,3,B);display.fillTriangle(mx,my-4,mx-4,my+4,mx+4,my+4,W);}
 else {display.fillCircle(mx,my,2,W);}
 textAt(1,56,"(c) OpenStreetMap");
}
void drawTurnSchematic(){
  bool l=direction=="L",r=direction=="R",straight=direction=="S";
  bool sl=direction=="SL",sr=direction=="SR";
  if(!(l||r||straight||sl||sr)){
    arrow(direction);rightCenter(label(direction).substring(0,10),18,1);
    if(exitNumber!="")rightCenter(String("EX ")+exitNumber,30,1);
    rightCenter(immediate?String("NOW"):approaching?String("NEAR"):distanceText,43,1);
    return;
  }
  int x=37,y=28,ex=l||sl?10:55,ey=sl||sr?13:y;
  if(straight){thick(x,53,x,17);display.fillTriangle(x,12,x-6,22,x+6,22,W);}
  else{
    int bendY=sl||sr?36:y;
    thick(x,53,x,bendY);thick(x,bendY,ex,ey);
    if(l)display.fillTriangle(ex-5,ey,ex+4,ey-6,ex+4,ey+6,W);
    else if(r)display.fillTriangle(ex+5,ey,ex-4,ey-6,ex-4,ey+6,W);
    else if(sl)display.fillTriangle(ex-4,ey-4,ex+7,ey-2,ex-1,ey+8,W);
    else display.fillTriangle(ex+4,ey-4,ex-7,ey-2,ex+1,ey+8,W);
  }
  // Rider marker is symbolic, not the measured location on a map.
  display.fillTriangle(x,46,x-5,57,x+5,57,W);
  rightCenter(immediate?String("NOW"):approaching?String("NEAR"):distanceText,20,distanceText.length()>5?1:2);
  if(roadName!="")rightCenter(roadName.substring(0,10),37,1);
  rightCenter("NOT MAP",50,1);
}
void drawDedicatedRoute(){
 String dist=immediate?String("NOW"):approaching?String("NEAR"):distanceText;
 textAt(0,1,(String("ROUTE ")+dist).substring(0,15));
 bool routeUp=v3Snapshot.y==40;
 textAt(98,1,routeUp?"R UP":"N UP");
 display.drawFastHLine(0,11,128,W);
 // Dedicated page deliberately shows only the verified engine's path.
 // Nearby road context remains on the combined navigation page.
 for(uint8_t i=0;i<v3Snapshot.count;i++){
  const auto &s=v3Snapshot.segments[i];
  display.drawLine(s.x1,s.y1,s.x2,s.y2,W);
  display.drawLine(s.x1,(s.y1<47?s.y1+1:47),s.x2,(s.y2<47?s.y2+1:47),W);
  display.drawLine((s.x1<127?s.x1+1:127),s.y1,(s.x2<127?s.x2+1:127),s.y2,W);
 }
 display.fillCircle(v3Snapshot.x,v3Snapshot.y,3,B);
 display.fillCircle(v3Snapshot.x,v3Snapshot.y,2,W);
 textAt(1,48,(String("LEFT ")+remaining).substring(0,21));
 textAt(1,56,"(c) OpenStreetMap");
}
void drawStreetPage(bool withRoute){
 if(!streetPageAvailable()){
  // Permanent discovery of the street-only page, but never stale roads/position.
  header("STREETS");
  if(!connected.load()||!linkSeen){center("PHONE OFFLINE",25);center("CONNECT PHONE",39);}
  else if(testMode){center("MAP PAUSED",25);center("BENCH TEST",39);}
  else if(mapStatusCode=="OFF"){center("MAP LAYER OFF",25);center("ENABLE IN PHONE",39);}
  else if(mapStatusCode=="GPS"){center("WAITING FOR GPS",25);center("CHECK PHONE GPS",39);}
  else if(mapStatusCode=="REGION"){center("NO REGIONAL MAP",25);center("DOWNLOAD IN APP",39);}
  else if(mapStatusCode=="ROADS"){center("NO ROADS FOUND",25);center("CHECK MAP REGION",39);}
  else if(mapStatusCode=="READ"){center("MAP UNAVAILABLE",25);center("CHECK PHONE APP",39);}
  else {center("WAITING FOR MAP",25);center("UPDATING POSITION",39);}
  dots();return;
 }
 int my=localMarkerY();
 textAt(1,1,withRoute?"ROUTE + ROADS":"STREETS");
 textAt(96,1,my==40?"UP":"N UP");
 display.drawFastHLine(0,11,128,W);
 for(uint8_t i=0;i<localMap.roads;i++){
  const auto &seg=localMap.segments[i];display.drawLine(seg.x1,seg.y1,seg.x2,seg.y2,W);
 }
 if(withRoute)for(uint8_t i=0;i<localMap.route;i++){
  const auto &seg=localMap.segments[localMap.roads+i];
  display.drawLine(seg.x1,seg.y1,seg.x2,seg.y2,W);
  display.drawLine(seg.x1,(seg.y1<47?seg.y1+1:47),seg.x2,(seg.y2<47?seg.y2+1:47),W);
  display.drawLine((seg.x1<127?seg.x1+1:127),seg.y1,(seg.x2<127?seg.x2+1:127),seg.y2,W);
 }
 display.fillCircle(64,my,3,B);
 if(my==40)display.fillTriangle(64,my-4,60,my+4,68,my+4,W);
 else display.fillCircle(64,my,2,W);
 textAt(1,48,withRoute?(String("MAP ONLY RX ")+String(uint32_t(millis()-localMapReceived)/1000)+"s"):String(localMap.source==2?"MATCHED POS":"GPS POS - NO ROUTE"));
 textAt(1,56,"(c) OpenStreetMap");
}
void render(){if(!pageAvailable(page))page=active?NAVIGATION:HOME;display.clearDisplay();display.setTextColor(W);display.setTextWrap(false);
 if(page==HOME){
  header("HOME");char t[8]="--:--",date[24]="Time not synced";clockStrings(t,date);
  if(theme==0){center(t,17,3);center(date,44);}
  else {textAt(4,18,t,2);textAt(4,42,date);textAt(79,18,speedText(),2);textAt(83,34,"km/h");}
  dots();
 } else if(page==NAV_DETAILS){
  header("JOURNEY");
  if(connected.load()&&linkSeen&&active){
   textAt(2,15,"REMAIN");textAt(72,15,"TIME");
   String rt=remainingMinutes<0?String("--"):(remainingMinutes<60?String(remainingMinutes)+"m":String(remainingMinutes/60)+"h"+String(remainingMinutes%60)+"m");
   textAt(2,25,remaining,remaining.length()<=5?2:1);
   textAt(72,25,rt,rt.length()<=4?2:1);
  }else{
   String status="NO ROUTE DATA";
   if(!connected.load())status="PHONE OFFLINE";
   else if(!linkSeen)status="DATA LINK LOST";
   else if(navState=="HEAD")status="HEADING ONLY";
   else if(navState=="REROUTE")status="REROUTING";
   else if(navState=="WAIT")status="NEXT INSTRUCTION";
   else if(navState=="START")status="STARTING ROUTE";
   else if(navState=="STALE")status="MAP UPDATE LATE";
   else if(navState=="SOURCE")status="NAV SOURCE LOST";
   else if(navState=="GPS")status="WAITING FOR GPS";
   else if(navState=="ARRIVED")status="YOU ARRIVED";
   else if(navState=="ROUTE_TIMEOUT")status="ROUTE DATA LOST";
   center(status,18);center("Route values --",32);
  }
  // Speed comes from independent GPS packets, not the navigation state.
  bool liveLink=connected.load()&&linkSeen;
  textAt(2,48,(active&&liveLink&&navState=="LAST"?String("OLD "):String("ETA "))+(active&&liveLink?eta:String("--:--")));
  textAt(76,48,(liveLink?speedText():String("--"))+"km/h");dots();
 } else if(page==NAV_MORE){
  header("ROAD");
  if(connected.load()&&linkSeen&&active){
   textAt(2,13,label(direction).substring(0,20));
   String road=roadName==""?String("Road not reported"):(roadName.substring(0,3)=="To "?roadName:String("Road: ")+roadName);
   textAt(2,24,road.substring(0,21));
   String nextLabel=nextDir==""?String("--"):label(nextDir);
   if(nextLabel.length()>14)nextLabel=nextLabel.substring(0,14);
   textAt(2,36,String("Then: ")+nextLabel);
   textAt(2,48,String("Lane: ")+(laneInfo==""?String("--"):laneInfo));dots();
  }else navStatus();
 } else if(page==MAP){
  drawDedicatedRoute();
 } else if(page==MAP_CONTEXT){
  drawStreetPage(true);
 } else if(page==STREET){
  drawStreetPage(false);
 } else if(page==SPEED){header("SPEED");center(speedText(),16,3);center("km/h",40);center("Course: "+courseText(),49);dots();}
 else if(page==TRIP){header("TRIP");textAt(2,15,"DIST "+(tripSeen?meters(tripMeters):String("--")));textAt(2,26,"TIME "+tripTime());textAt(2,38,"AVG "+statText(average)+" km/h");textAt(2,49,"MAX "+statText(maximum)+" km/h");dots();}
 else if(page==CONNECTION){header("LINK");center(connected.load()?(linkSeen?"CONNECTED":"WAITING FOR DATA"):"PHONE OFFLINE",17);center(battery<0?"Battery: --":String("Battery: ")+battery+"%"+(charging?" CHG":""),28);center(clockSynced?"Clock synced":"Clock not synced",39);center(rideSeen&&speedKph>=0?"GPS speed valid":"GPS speed unavailable",49);dots();}
 else if(page==SYSTEM){header("SYSTEM");textAt(2,16,"Firmware: MAP+2");textAt(2,27,"Uptime: "+String(millis()/1000)+"s");textAt(2,38,"RAM: "+String(ESP.getFreeHeap()/1024)+" KB");textAt(2,49,"Packets: "+String(rx));dots();}
 else {
  if(connected.load()&&linkSeen&&active)drawCombinedNavigation();
  else {header("NAV");navStatus();}
 }
 display.display();
}
void setup(){Serial.begin(115200);pinMode(25,INPUT_PULLUP);pinMode(26,INPUT_PULLUP);Wire.begin(21,22);if(!display.begin(0x3C,true)){Serial.println("OLED failed");while(true)delay(100);}display.setContrast(contrast);display.setTextColor(W);display.setTextWrap(false);setenv("TZ","IST-5:30",1);tzset();display.clearDisplay();center("WELCOME",3);center("HERRY",17,3);center("NEW BIKE DASH RIDE",49);display.display();boot=millis();packets=xQueueCreate(16,sizeof(Packet));if(!packets){while(true)delay(100);}BLEDevice::init("Bike_Dashboard_301");BLEDevice::setMTU(128);auto server=BLEDevice::createServer();server->setCallbacks(new ServerCB());auto service=server->createService(SERVICE_UUID);auto c=service->createCharacteristic(CHAR_UUID,BLECharacteristic::PROPERTY_WRITE|BLECharacteristic::PROPERTY_WRITE_NR);c->setCallbacks(new DataCB());service->start();auto adv=BLEDevice::getAdvertising();adv->addServiceUUID(SERVICE_UUID);adv->start();Serial.println("RIDE-IT DESTINATION STREET READY");}
// Only the old maneuver survives a short V3 transport interruption.
 // No route, no distance or NOW/NEAR flag, no refresh of the packet timestamp.
void routeWatchdog(uint32_t n){
 if(!connected.load()||!linkSeen||navState=="IDLE"||navState=="ROUTE_TIMEOUT")return;
 uint32_t age=n-lastNav;
 if(age<=(v3Live?9000u:NAV_TIMEOUT))return;
 if(v3Live&&active&&!testMode&&age<=30000u&&(navState=="ACTIVE"||navState=="LAST")){
  if(navState!="LAST"){
   if(localMap.source!=1&&localMap.source!=3){localMap=localmap::Frame{};localMapReceived=0;}
   v3Preview=false;
   distanceText="--";eta="--:--";remaining="--";remainingMinutes=-1;
   nextDir="";laneInfo="";immediate=false;approaching=false;navState="LAST";
   Serial.println("ROUTE GAP: LAST instruction only (BLE link alive)");
  }
  return;
 }
 Serial.println("TIMEOUT: route packets (BLE link alive)");
 bool preserveStreet=!testMode&&(localMap.source==1||localMap.source==3);
 localmap::Frame saved=preserveStreet?localMap:localmap::Frame{};
 uint32_t received=localMapReceived;
 clearNav("ROUTE_TIMEOUT");
 if(preserveStreet){localMap=saved;localMapReceived=received;}
}
void loop(){if(resetLink.exchange(false)){resetSession();Serial.println(connected.load()?"BLE SESSION: connected":"BLE SESSION: disconnected");}Packet p;while(xQueueReceive(packets,&p,0)==pdTRUE){if(connected.load()&&p.generation==generation.load()){if(p.text[0]=='^')parseLocalMap(reinterpret_cast<const uint8_t*>(p.text),p.len);else if(p.text[0]=='~')parseAscii(reinterpret_cast<const uint8_t*>(p.text),p.len);else if(uint8_t(p.text[0])==bikev3::MARKER)parseBinary(reinterpret_cast<const uint8_t*>(p.text),p.len);else parse(String(p.text));}}uint32_t n=millis();if(linkSeen&&n-lastLink>LINK_TIMEOUT){Serial.println("TIMEOUT: BLE data link");linkSeen=false;battery=-1;charging=false;routeEngaged=false;v3Receiver.clear();clearRide();clearNav("STALE");}routeWatchdog(n);if(compassDeg>=0&&n-lastCompass>GPS_TIMEOUT){compassDeg=-1;compassRef="-";}if(rideSeen&&n-lastGps>GPS_TIMEOUT){rideSeen=false;speedKph=course=-1;}if(tripSeen&&n-lastTrip>TRIP_TIMEOUT)tripSeen=false;if(statsSeen&&n-lastStats>TRIP_TIMEOUT)statsSeen=false;if(n-boot>=2500){button(prev,false);button(next,true);if(n-lastDraw>=100){render();lastDraw=n;}}delay(5);}

#pragma once
#include "Wire.h"
#include <cassert>
#include <vector>
#define SH110X_WHITE 1
#define SH110X_BLACK 0
struct Adafruit_SH1106G {
 int x=0,y=0,sz=1;
 std::vector<String> printed;
 Adafruit_SH1106G(int,int,WireMock*,int){}
 bool begin(int,bool){return true;} void setTextSize(int s){sz=s;} void setCursor(int a,int b){x=a;y=b;}
 void pt(int a,int b){assert(a>=0 && a<128 && b>=0 && b<64);}
 void box(int a,int b,int w,int h){if(w<=0||h<=0)return;pt(a,b);pt(a+w-1,b+h-1);}
 void print(String s){printed.push_back(s);if(s.length()){box(x,y,6*sz*(int)s.length(),8*sz);x+=6*sz*(int)s.length();}}
 void setTextColor(int){} void setTextWrap(bool){} void clearDisplay(){printed.clear();} void display(){} void setContrast(int){}
 void drawLine(int a,int b,int c,int d,int){pt(a,b);pt(c,d);}
 void drawRect(int a,int b,int w,int h,int){box(a,b,w,h);}
 void drawFastVLine(int a,int b,int h,int){box(a,b,1,h);}
 void fillRect(int a,int b,int w,int h,int){box(a,b,w,h);}
 void drawFastHLine(int a,int b,int w,int){box(a,b,w,1);}
 void fillCircle(int a,int b,int r,int){box(a-r,b-r,r*2+1,r*2+1);}
 void drawCircle(int a,int b,int r,int){box(a-r,b-r,r*2+1,r*2+1);}
 void fillTriangle(int a,int b,int c,int d,int e,int f,int){pt(a,b);pt(c,d);pt(e,f);}
};

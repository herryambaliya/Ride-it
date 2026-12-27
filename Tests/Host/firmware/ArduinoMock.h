#pragma once
#include <string>
#include <algorithm>
#include <iostream>
#include <cstdint>
#include <cstring>
#include <cstdlib>
#include <cstdio>
#include <queue>
#include <cmath>
#include <ctime>
using std::max;
class String {
 std::string s;
 public:
 String(){} String(const char* p):s(p){} String(std::string p):s(p){} String(int n):s(std::to_string(n)){} String(long n):s(std::to_string(n)){} String(unsigned n):s(std::to_string(n)){} String(unsigned long n):s(std::to_string(n)){} String(double x,int prec){char b[80];snprintf(b,sizeof(b),"%.*f",prec,x);s=b;}
 size_t length() const{return s.length();} const char* c_str()const{return s.c_str();} char operator[](size_t i)const{return s[i];}
 bool operator==(const String& o)const{return s==o.s;} bool operator!=(const String& o)const{return s!=o.s;}
 String operator+(const String& o)const{return s+o.s;} bool endsWith(String e)const{return s.size()>=e.s.size()&&s.compare(s.size()-e.s.size(),e.s.size(),e.s)==0;}
 String substring(size_t a,size_t b=std::string::npos)const{return a>=s.size()?String():String(s.substr(a,b==std::string::npos?b:b-a));}
 int indexOf(char c)const{auto i=s.find(c);return i==std::string::npos?-1:i;} long toInt()const{return strtol(s.c_str(),nullptr,10);}
 void trim(){auto first=s.find_first_not_of(" \r\n\t"); if(first==std::string::npos){s.clear();return;}s=s.substr(first,s.find_last_not_of(" \r\n\t")-first+1);}
};
inline String operator+(const char* a,const String& b){return String(a)+b;}
inline uint32_t fakeTime=0;
inline uint32_t millis(){return fakeTime;}
inline void delay(int n){fakeTime+=n;} 
#define INPUT_PULLUP 1
inline void pinMode(int,int){} inline bool digitalRead(int){return true;}
struct SerialMock{void begin(int){} void println(String s){std::cout<<s.c_str()<<"\n";}}; inline SerialMock Serial;
struct ESPMock{unsigned getFreeHeap(){return 10000;}}; inline ESPMock ESP;

#pragma once
#include "ArduinoMock.h"
struct BLEServer; struct BLECharacteristic;
struct BLEServerCallbacks{virtual void onConnect(BLEServer*){} virtual void onDisconnect(BLEServer*){}};
struct BLECharacteristicCallbacks{virtual void onWrite(BLECharacteristic*){}};
struct BLECharacteristic{enum {PROPERTY_WRITE=1,PROPERTY_WRITE_NR=2}; String value; String getValue(){return value;} void setCallbacks(BLECharacteristicCallbacks*){};};
struct BLEService{BLECharacteristic* createCharacteristic(const char*,int){static BLECharacteristic c;return &c;}void start(){}};
struct BLEServer{void setCallbacks(BLEServerCallbacks*){} BLEService* createService(const char*){static BLEService s;return &s;}};
struct BLEAdvertising{void addServiceUUID(const char*){}void start(){}};
struct BLEDevice{static void init(const char*){} static void setMTU(int){}static BLEServer* createServer(){static BLEServer s;return &s;}static BLEAdvertising* getAdvertising(){static BLEAdvertising a;return &a;}static void startAdvertising(){}};

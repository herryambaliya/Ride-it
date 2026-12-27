#pragma once
#include <cstdlib>
#include <cstring>
#include <queue>
#include <vector>
struct Q{size_t len;std::queue<std::vector<char>> data;};
using QueueHandle_t=Q*;
inline Q* xQueueCreate(size_t,size_t len){return new Q{len,{}};}
inline int xQueueSend(Q*q,void* p,int){auto* ptr=(char*)p;q->data.push(std::vector<char>(ptr,ptr+q->len));return 1;}
inline int xQueueReceive(Q*q,void*p,int){if(q->data.empty())return 0;memcpy(p,q->data.front().data(),q->len);q->data.pop();return 1;}

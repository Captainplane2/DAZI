package com.dageban.verify;

import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Map;

@Service
class NotificationRestService {
    private final StudentVerifyMapper mapper;
    NotificationRestService(StudentVerifyMapper mapper) { this.mapper=mapper; }
    Map<String,Object> page(long userId,int page,int size) {
        int current=Math.max(1,page),limit=Math.min(100,Math.max(1,size));
        return Map.of("records",mapper.notifications(userId,(current-1)*limit,limit),"total",mapper.notificationCount(userId),"page",current,"size",limit);
    }
    void read(long userId,List<Long> ids) { mapper.markRead(userId,ids); }
}

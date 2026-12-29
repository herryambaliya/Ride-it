package com.herry.bikedashboard.v3;

import java.util.*;
import com.herry.bikedashboard.v3.RouteGeometry.Point;

/** Keep at most the primary plus two real distinct paths. No synthetic routes. */
public final class RouteChoices {
    public static final int MAX_ALTERNATES=2;
    private RouteChoices() {}
    public static List<ValhallaRoute> validated(List<ValhallaRoute> candidates) {
        if(candidates==null||candidates.isEmpty()||candidates.get(0)==null)
            throw new IllegalArgumentException("No primary route");
        List<ValhallaRoute> out=new ArrayList<>();
        ValhallaRoute primary=candidates.get(0);
        out.add(primary);
        for(int i=1;i<candidates.size()&&out.size()<MAX_ALTERNATES+1;i++){
            ValhallaRoute r=candidates.get(i);
            if(r==null||ValhallaRoute.distance(primary.requestedStart,r.requestedStart)>1 ||
                ValhallaRoute.distance(primary.requestedEnd,r.requestedEnd)>1)continue;
            boolean duplicate=false;
            for(ValhallaRoute previous:out)if(sameShape(previous,r)){duplicate=true;break;}
            if(!duplicate)out.add(r);
        }
        return Collections.unmodifiableList(out);
    }
    static boolean sameShape(ValhallaRoute a,ValhallaRoute b){
        if(a.points.size()!=b.points.size())return false;
        for(int i=0;i<a.points.size();i++){
            Point p=a.points.get(i),q=b.points.get(i);
            if(p.lat!=q.lat||p.lon!=q.lon)return false;
        }
        return true;
    }
    public static ValhallaRoute select(List<ValhallaRoute> choices,int index) {
        if(choices==null||index<0||index>=choices.size())return null;
        return choices.get(index);
    }
}

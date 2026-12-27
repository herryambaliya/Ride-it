package com.herry.bikedashboard.v3;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Arrays;

/** Printable transport for the existing V3 binary payload and CRC.
 *  Characteristic writes are 20 bytes or less, with no NUL or high-bit bytes.
 *  ~ + 6 base64-url sequence digits + 1 index + 1 count + <=11 data digits.
 *  Up to eight body bytes per fragment; full unsigned 32-bit sequence retained.
 */
public final class V31Transport {
    private V31Transport() {}
    private static final String ALPHABET="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    public static final int CHUNK=8;
    private static char digit(int x){return ALPHABET.charAt(x);}
    public static int digit(char c){return ALPHABET.indexOf(c);}
    public static List<byte[]> frames(V3Protocol.Snapshot s,int sequence) {
        return encode(V3Protocol.payload(s),sequence);
    }
    public static List<byte[]> encode(byte[] payload,int sequence) {
        if(payload.length<5||payload.length>V3Protocol.MAX_BODY)throw new IllegalArgumentException("payload");
        int count=(payload.length+CHUNK-1)/CHUNK;
        List<byte[]> out=new ArrayList<>();
        for(int i=0;i<count;i++){
            StringBuilder header=new StringBuilder("~");
            for(int shift=30;shift>=0;shift-=6)header.append(digit((sequence>>>shift)&63));
            header.append(digit(i)).append(digit(count));
            int offset=i*CHUNK;
            String encoded=Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOfRange(payload,offset,Math.min(payload.length,offset+CHUNK)));
            byte[] bytes=(header+encoded).getBytes(StandardCharsets.US_ASCII);
            if(bytes.length>20)throw new IllegalStateException("frame too long");
            out.add(bytes);
        }
        return Collections.unmodifiableList(out);
    }
}

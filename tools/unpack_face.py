"""Unpacks a recorded FS1 Pro watch face (PCBL file) on the laptop. It never talks to the watch.

Usage: python tools/unpack_face.py captures/face_file.bin captures/face_unpacked.bin
"""
import struct,sys
def qlz3(s,size):
    p=0;d=bytearray();cw=1;last=size-1-10
    s=s+b'\0'*8
    while True:
        if cw==1: cw=struct.unpack_from('<I',s,p)[0];p+=4
        f=struct.unpack_from('<I',s,p)[0]
        if cw&1:
            cw>>=1
            if f&3==0: o=(f&255)>>2;n=3;p+=1
            elif f&2==0: o=(f&0xffff)>>2;n=3;p+=2
            elif f&1==0: o=(f&0xffff)>>6;n=((f>>2)&15)+3;p+=2
            elif f&127!=3: o=(f>>7)&0x1ffff;n=((f>>2)&31)+2;p+=3
            else: o=f>>15;n=((f>>7)&255)+3;p+=4
            assert 0<o<=len(d),(o,len(d))
            for _ in range(n): d.append(d[-o])
        elif len(d)<=last: d.append(s[p]);p+=1;cw>>=1
        else:
            while len(d)<size:
                if cw==1: p+=4;cw=1<<31
                d.append(s[p]);p+=1;cw>>=1
            return bytes(d),p
if __name__=='__main__':
    b=open(sys.argv[1],'rb').read();i=0;out=b'';flags=set();n=0
    while i<len(b):
        m,z,v,z2,tot,off,cnt,idx,u,c=struct.unpack_from('<4sIIIIIHHHH',b,i)
        assert m==b'PCBL' and off==len(out) and idx==n,(i,m,off,idx)
        fl,cs,us=struct.unpack_from('<BII',b,i+32); flags.add(fl); assert cs==c and us==u,(cs,c,us,u)
        r,used=(qlz3(b[i+41:i+32+c],us) if fl&1 else (b[i+41:i+41+us],us))
        assert len(r)==us; assert used==c-9,(idx,used,c-9)
        out+=r;i+=32+c;n+=1
    assert n==cnt and len(out)==tot
    print('parts',n,'unpacked',len(out),'flags',[hex(x) for x in flags]); open(sys.argv[2],'wb').write(out)

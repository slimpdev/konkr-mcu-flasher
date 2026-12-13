"""Inspect private files locally. Print aggregate properties only."""
import argparse
import hashlib
from pathlib import Path
import re
import struct
import zipfile


def tables(data):
    for pos in range(0,len(data)-64+1,256):
        stack,reset,*rest=struct.unpack_from("<16I",data,pos)
        if not (0x20000000<stack<0x20100000 and stack%4==0 and
                0x08000001<=reset<0x08100000 and reset&1): continue
        if sum(0x08000000<x<0x08100000 and x&1 for x in rest)<4: continue
        yield pos,stack,reset


def windows(data):
    return {data[i:i+32] for i in range(0,len(data)-31,4) if len(set(data[i:i+32]))>=8}


def describe(name,data):
    print(name,len(data),hashlib.sha256(data).hexdigest())
    for vector in tables(data):
        print("  vector",*(hex(v) for v in vector))
    for gap in re.finditer(rb"\xff{256,}",data):
        print("  FF half-open",hex(gap.start()),hex(gap.end()))


def compare(ab,b):
    if not b: raise ValueError("Empty payload")
    return ab.find(b),len(windows(ab)&windows(b))


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("archives",type=Path,nargs="+")
    parser.add_argument("--stock",type=Path)
    args=parser.parse_args()
    stock=args.stock.read_bytes() if args.stock else None
    if stock: describe("Stock",stock)
    for path in args.archives:
        with zipfile.ZipFile(path) as z:
            for entry in z.namelist():
                if not entry.endswith("dfu_update_ab.txt"): continue
                def get(name):
                    key=entry[:-len("dfu_update_ab.txt")]+name
                    if z.namelist().count(key)!=1 or z.getinfo(key).file_size>512*1024:
                        raise ValueError("Unexpected package member")
                    return z.read(key)
                ab,b=[get("dfu_update_"+k+".txt") for k in ("ab","b")]
                for k,img in (("ab",ab),("b",b)):
                    v=get("aya_android_handler_firmware_version_"+k+".txt").strip()
                    if not v.isdigit() or len(v)>8: raise ValueError("Unexpected version")
                    describe(k.upper()+" "+v.decode(),img)
                print("B offset (-1 absent), shared windows",compare(ab,b))
                if stock:
                    print("Stock in AB",compare(ab,stock),"stock vs B",compare(b,stock))


if __name__=="__main__": main()

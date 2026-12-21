#!/usr/bin/env python3
"""Extract ELM327 traffic (classic Bluetooth SPP or BLE) from an Android btsnoop_hci.log.

Usage:
  btsnoop_elm.py LOG                 # print the ELM conversation (TX/RX lines with timestamps)
  btsnoop_elm.py LOG --att           # dump raw ATT packets (handles, opcodes) to find the BLE layout
  btsnoop_elm.py LOG --pairs OUT.tsv # write request -> reply pairs as TSV
"""
import argparse
import re
import datetime as dt
import struct
import sys

EPOCH_DELTA_US = 0x00DCDDB30F2F8000  # btsnoop epoch (year 0) -> Unix epoch, in microseconds

ATT_NAMES = {
    0x01: "ERROR_RSP", 0x02: "MTU_REQ", 0x03: "MTU_RSP", 0x08: "READ_BY_TYPE_REQ",
    0x09: "READ_BY_TYPE_RSP", 0x10: "READ_BY_GROUP_REQ", 0x11: "READ_BY_GROUP_RSP",
    0x04: "FIND_INFO_REQ", 0x05: "FIND_INFO_RSP", 0x12: "WRITE_REQ", 0x13: "WRITE_RSP",
    0x52: "WRITE_CMD", 0x1B: "NOTIFY", 0x1D: "INDICATE", 0x1E: "CONFIRM",
}


def records(path):
    with open(path, "rb") as f:
        hdr = f.read(16)
        if hdr[:8] != b"btsnoop\0":
            sys.exit("not a btsnoop file")
        datalink = struct.unpack(">I", hdr[12:16])[0]
        if datalink != 1002:
            sys.exit(f"unsupported datalink {datalink}")
        while True:
            rh = f.read(24)
            if len(rh) < 24:
                return
            _orig, incl, flags, _drops, ts = struct.unpack(">IIIIq", rh)
            data = f.read(incl)
            received = bool(flags & 1)
            # Android writes local wall-clock time into the log, so do not apply a timezone.
            t = dt.datetime(1970, 1, 1) + dt.timedelta(microseconds=ts - EPOCH_DELTA_US)
            yield t, received, data


def l2cap_packets(path):
    """Yield (time, received, acl_handle, cid, payload), reassembling fragmented ACL packets."""
    pending = {}
    for t, rx, data in records(path):
        if len(data) < 5 or data[0] != 0x02:  # H4 ACL
            continue
        hf, ln = struct.unpack("<HH", data[1:5])
        handle, pb = hf & 0x0FFF, (hf >> 12) & 0x3
        payload = data[5:5 + ln]
        key = (handle, rx)
        if pb == 0x1:  # continuation
            if key not in pending:
                continue
            pending[key][1] += payload
        else:
            pending[key] = [t, bytearray(payload)]
        start_t, buf = pending[key]
        if len(buf) < 4:
            continue
        l2len, cid = struct.unpack("<HH", buf[:4])
        if len(buf) < 4 + l2len:
            continue
        del pending[key]
        yield start_t, rx, handle, cid, bytes(buf[4:4 + l2len])


def att_packets(path):
    """BLE: yield (time, received, acl_handle, att_bytes)."""
    for t, rx, h, cid, p in l2cap_packets(path):
        if cid == 0x0004:
            yield t, rx, h, p


def rfcomm_data(path):
    """Classic Bluetooth SPP: yield (time, received, acl_handle, data) from RFCOMM UIH frames."""
    for t, rx, h, cid, p in l2cap_packets(path):
        if cid < 0x40 or len(p) < 4:
            continue
        dlci, ctrl = p[0] >> 2, p[1]
        if dlci == 0 or (ctrl & 0xEF) != 0xEF:  # multiplexer control or not a UIH frame
            continue
        if p[2] & 1:
            ln, hdr = p[2] >> 1, 3
        else:
            ln, hdr = (p[2] >> 1) | (p[3] << 7), 4
        if ctrl & 0x10:  # P/F bit set on UIH = a credit byte comes first
            hdr += 1
        data = p[hdr:hdr + ln]
        if data:
            yield t, rx, h, data


def ble_data(path):
    """BLE: yield (time, received, acl_handle, data) from writes and notifications."""
    for t, rx, h, att in att_packets(path):
        if len(att) > 3 and ((not rx and att[0] in (0x52, 0x12)) or (rx and att[0] in (0x1B, 0x1D))):
            yield t, rx, h, att[3:]


def dump_att(path):
    for t, rx, h, att in att_packets(path):
        op = att[0]
        name = ATT_NAMES.get(op, f"0x{op:02x}")
        print(f"{t:%H:%M:%S.%f} {'RX' if rx else 'TX'} acl={h:#05x} {name:18} {att[1:].hex(' ')}")


def elm_chunks(path):
    """Data chunks of ELM327 connections only, over classic SPP or BLE.

    A connection counts as ELM327 if the phone wrote a line starting with 'AT' on it.
    Traffic to other Bluetooth devices (watches, headphones) is ignored.
    """
    chunks = sorted(list(rfcomm_data(path)) + list(ble_data(path)), key=lambda c: c[0])
    keep = {h for _t, rx, h, d in chunks if not rx and re.match(rb"AT[A-Z@]", d)}
    return [c for c in chunks if c[2] in keep]


def elm_stream(path):
    """Yield (time, 'TX'|'RX', text); replies are joined up to the ELM '>' prompt."""
    rx_buf, rx_t = "", None
    for t, rx, _h, d in elm_chunks(path):
        text = d.decode("ascii", "replace")
        if not rx:
            if text.strip():
                yield t, "TX", text.strip()
            continue
        if rx_t is None:
            rx_t = t
        rx_buf += text
        while ">" in rx_buf:
            reply, rx_buf = rx_buf.split(">", 1)
            reply = " | ".join(x.strip() for x in reply.replace("\r", "\n").split("\n") if x.strip())
            yield rx_t, "RX", reply
            rx_t = t if rx_buf.strip() else None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("log")
    ap.add_argument("--att", action="store_true")
    ap.add_argument("--pairs")
    a = ap.parse_args()
    if a.att:
        dump_att(a.log)
        return
    if a.pairs:
        last = None
        with open(a.pairs, "w") as out:
            out.write("time\trequest\treply\n")
            for t, d, text in elm_stream(a.log):
                if d == "TX":
                    last = (t, text)
                elif last:
                    out.write(f"{last[0]:%H:%M:%S.%f}\t{last[1]}\t{text}\n")
                    last = None
        return
    for t, d, text in elm_stream(a.log):
        print(f"{t:%H:%M:%S.%f} {d} {text}")


if __name__ == "__main__":
    main()

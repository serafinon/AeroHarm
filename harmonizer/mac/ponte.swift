import CoreMIDI
import Foundation
// Ponte fra DalVivo.kt e l'AE-20: da standard input righe esadecimali da mandare,
// su standard output i byte ricevuti. Il MIDI di Java smetteva di ricevere.
setvbuf(stdout, nil, _IOLBF, 0)
var c = MIDIClientRef(); MIDIClientCreate("ponte" as CFString, nil, nil, &c)
func nome(_ e: MIDIEndpointRef) -> String { var s: Unmanaged<CFString>?; MIDIObjectGetStringProperty(e, kMIDIPropertyDisplayName, &s); return (s?.takeRetainedValue() as String?) ?? "" }
guard let d = (0..<MIDIGetNumberOfDestinations()).map({ MIDIGetDestination($0) }).first(where: { nome($0) == "AE-20 MIDI IN1" }),
      let s = (0..<MIDIGetNumberOfSources()).map({ MIDIGetSource($0) }).first(where: { nome($0) == "AE-20 MIDI OUT1" }) else { print("ERRORE AE-20 non collegato"); exit(1) }
var o = MIDIPortRef(), p = MIDIPortRef()
MIDIOutputPortCreate(c, "o" as CFString, &o)
MIDIInputPortCreateWithBlock(c, "i" as CFString, &p) { l, _ in
    for q in l.unsafeSequence() {
        print(withUnsafeBytes(of: q.pointee.data) { $0.prefix(Int(q.pointee.length)).map { String(format: "%02X", $0) }.joined(separator: " ") })
    }
}
MIDIPortConnectSource(p, s, nil); print("PRONTO")
while let r = readLine() {
    let m = r.split(separator: " ").compactMap { UInt8($0, radix: 16) }; if m.isEmpty { continue }
    var l = MIDIPacketList(); let k = MIDIPacketListInit(&l)
    _ = MIDIPacketListAdd(&l, 1024, k, 0, m.count, m); MIDISend(o, d, &l)
}

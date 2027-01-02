import CoreMIDI
import Foundation
// Prepara e salva una scena dell'AE-20 da suonare con AeroHarm.
//   scena stato                      controlla la scena in uso e legge il sistema (non scrive)
//   scena elenco <banco>             nomi delle 50 scene del banco utente 1-12 (non scrive)
//   scena prepara                    corregge nella scena in uso i valori che servono all'app
//   scena voci                       da' alle parti 2-4 suono, EQ ed effetto della parte 1, poi prepara
//   scena nome <testo>               nome della scena in uso, al massimo 16 caratteri
//   scena libera                     prima posizione vuota del banco 3 (non scrive)
//   scena salva                      salva la scena in uso nella prima posizione vuota del banco 3
//   --simula                         legge dallo strumento ma tiene le scritture in memoria
//   --da <banco> <pos>               con --simula: parte da una scena utente invece che da quella in uso
//   --preset <n>                     con --simula: parte dalla scena preset n (1-480)
//
// Le impostazioni di SISTEMA non si scrivono mai: scrivi() accetta solo la
// scena in uso (01 00) e le scene utente (40 00 - 44 57), e ogni comando che
// scrive confronta il sistema prima e dopo.

func esci(_ s: String) -> Never { print("ERRORE: " + s); exit(1) }
var arg = Array(CommandLine.arguments.dropFirst())
func opzione(_ n: String, _ quanti: Int = 0) -> [Int]? {
    guard let i = arg.firstIndex(of: n) else { return nil }
    guard i + quanti < arg.count else { esci("\(n) vuole \(quanti) numeri") }
    let v = arg[(i + 1)..<(i + 1 + quanti)].map { Int($0) ?? -1 }
    arg.removeSubrange(i...(i + quanti)); return v
}
let simula = opzione("--simula") != nil
let da = opzione("--da", 2), preset = opzione("--preset", 1)

// ------------------------------------------------------------------- MIDI
var client = MIDIClientRef(); MIDIClientCreate("scena" as CFString, nil, nil, &client)
func nomePorta(_ e: MIDIEndpointRef) -> String { var s: Unmanaged<CFString>?; MIDIObjectGetStringProperty(e, kMIDIPropertyDisplayName, &s); return (s?.takeRetainedValue() as String?) ?? "" }
guard let dest = (0..<MIDIGetNumberOfDestinations()).map({ MIDIGetDestination($0) }).first(where: { nomePorta($0) == "AE-20 MIDI IN1" }) else { esci("AE-20 non collegato al Mac") }
var outPort = MIDIPortRef(); MIDIOutputPortCreate(client, "out" as CFString, &outPort)
let lock = NSLock(); var buffer: [UInt8] = []; var messaggi: [[UInt8]] = []
var inPort = MIDIPortRef()
MIDIInputPortCreate(client, "in" as CFString, { lista, _, _ in
    var p = lista.pointee.packet
    for _ in 0..<lista.pointee.numPackets {
        let b = withUnsafeBytes(of: p.data) { Array($0.prefix(Int(p.length))) }
        lock.lock()
        for x in b {
            if x == 0xF0 { buffer = [x] }
            else if x == 0xF7 { if !buffer.isEmpty { buffer.append(x); messaggi.append(buffer); buffer = [] } }
            else if x >= 0xF8 { } else if x >= 0x80 { buffer = [] }
            else if !buffer.isEmpty { buffer.append(x) }
        }
        lock.unlock()
        p = MIDIPacketNext(&p).pointee
    }
}, nil, &inPort)
for i in 0..<MIDIGetNumberOfSources() { let s = MIDIGetSource(i); if nomePorta(s) == "AE-20 MIDI OUT1" { MIDIPortConnectSource(inPort, s, nil) } }

func a7(_ n: Int) -> [UInt8] { [21, 14, 7, 0].map { UInt8((n >> $0) & 0x7F) } }
func n7(_ b: ArraySlice<UInt8>) -> Int { b.reduce(0) { $0 << 7 | Int($1) } }
func roland(_ cmd: UInt8, _ corpo: [UInt8]) {
    let sum = UInt8((128 - corpo.reduce(0) { $0 + Int($1) } % 128) % 128)
    let m = [0xF0, 0x41, 0x10, 0, 0, 0, 0x7D, cmd] + corpo + [sum, 0xF7]
    var l = MIDIPacketList(); let p = MIDIPacketListInit(&l)
    _ = MIDIPacketListAdd(&l, 1024, p, 0, m.count, m); MIDISend(outPort, dest, &l)
}
var memoria: [Int: UInt8] = [:]      // scritture tenute in memoria con --simula

func leggi(_ base: Int, _ size: Int) -> [UInt8] {
    for _ in 0..<2 {                  // un secondo tentativo se la risposta si perde
        lock.lock(); messaggi = []; lock.unlock()
        roland(0x11, a7(base) + a7(size))
        var d = [UInt8?](repeating: nil, count: size)
        let fine = Date().addingTimeInterval(1)
        while Date() < fine {
            usleep(2000)
            lock.lock(); let ms = messaggi; lock.unlock()
            for m in ms where m.count > 14 && m[7] == 0x12 {
                let ad = n7(m[8..<12])
                for (k, x) in m[12..<(m.count - 2)].enumerated() { let o = ad + k - base; if o >= 0 && o < size { d[o] = x } }
            }
            if !d.contains(where: { $0 == nil }) { return d.enumerated().map { memoria[base + $0.0] ?? $0.1! } }
        }
    }
    esci("l'AE-20 non risponde all'indirizzo " + a7(base).map { String(format: "%02X", $0) }.joined(separator: " "))
}

let IN_USO = 0x01 << 21, UTENTE = 0x40 << 21, PRESET = 0x50 << 21
func scrivibile(_ a: Int, _ n: Int) -> Bool {
    let f = a + n - 1
    return (a >= IN_USO && f < IN_USO + (1 << 14)) || (a >= UTENTE && f < UTENTE + (600 << 14))
}
func scrivi(_ a: Int, _ d: [UInt8]) {
    guard scrivibile(a, d.count) else { esci("scrittura rifiutata fuori dalle scene: " + a7(a).map { String(format: "%02X", $0) }.joined(separator: " ")) }
    if simula { for (k, x) in d.enumerated() { memoria[a + k] = x }; return }
    roland(0x12, a7(a) + d); usleep(60_000)
}

// ------------------------------------------------------------------ scena
var blocchi: [(Int, Int)] = [(0, 0x5A)]
for a in Array(0x01...0x0A) + [0x0F, 0x10] + Array(0x12...0x1C) + [0x21, 0x22, 0x24] { blocchi.append((a << 7, 0x20)) }
for a in [0x0D, 0x0E, 0x11, 0x1F, 0x20, 0x23] { blocchi.append((a << 7, 0x40)) }
for a in [0x0B, 0x1D] { blocchi.append((a << 7, 0x80)) }
for p in 0..<5 { blocchi.append(((0x30 + p) << 7, 0x65)); blocchi.append(((0x40 + p) << 7, 0x09)); blocchi.append(((0x50 + 2 * p) << 7, 0x90)) }
blocchi += [(0x60 << 7, 0x2D), (0x61 << 7, 0x2D), (0x70 << 7, 0x54), (0x71 << 7, 0x54), (0x72 << 7, 0x53), (0x73 << 7, 0x90)]
blocchi.sort { $0.0 < $1.0 }
func scenaIntera(_ base: Int) -> [[UInt8]] { blocchi.map { leggi(base + $0.0, $0.1) } }

func nomeDi(_ base: Int) -> String { String(bytes: leggi(base, 16), encoding: .ascii)!.trimmingCharacters(in: .whitespaces) }
func posizione(_ b: Int, _ p: Int) -> Int {
    guard (1...12).contains(b), (1...50).contains(p) else { esci("banco 1-12, posizione 1-50") }
    return UTENTE + (((b - 1) * 50 + p - 1) << 14)
}

/// Quello che l'app chiede alla scena: (descrizione, offset nella scena, byte).
var richiesti: [(String, Int, [UInt8])] = [
    // le scene dei fiati Roland traspongono: l'app ragiona in note reali
    ("trasposizione e ottava della scena a 0", 0x14, [0x40, 0x40]),
    ("Tx Channel 16", 0x60 << 7, [0x0F]), ("Tx Channel 16, secondo blocco", 0x61 << 7, [0x0F]),
    ("S1 uscita MIDI: CC86 Momentary 0-127", 0x13 << 7, [0x55, 0, 0, 0x7F, 0, 0x7F, 1, 0]),
    ("S2 uscita MIDI: CC87 Momentary 0-127", 0x14 << 7, [0x56, 0, 0, 0x7F, 0, 0x7F, 1, 0]),
    ("fiato 1 uscita MIDI: CC11", 0x1D << 7, [0x0B]), ("fiato 2 uscita MIDI: CC2", 0x1D << 7 | 0x10, [0x02]),
    ("morso giu' uscita MIDI: Bend Down", 0x1F << 7, [0x5F]), ("morso su uscita MIDI: Bend Up", 0x20 << 7, [0x60]),
]
for p in 1...5 {
    let b = (0x2F + p) << 7
    richiesti.append(("parte \(p): accesa", b | 0x01, [1]))
    richiesti.append(("parte \(p): Coarse e Fine Tune 0", b | 0x16, [0x40, 0x40]))
    if p > 1 {
        richiesti.append(("parte \(p): Mono, Legato On", b | 0x24, [0, 1]))
        richiesti.append(("parte \(p): Unison Off", b | 0x2A, [0]))
    }
}
func mancanti() -> [(String, Int, [UInt8])] { richiesti.filter { leggi(IN_USO + $0.1, $0.2.count) != $0.2 } }

// ---------------------------------------------------------------- sistema
func sistema() -> [UInt8] {
    var z: [(Int, Int)] = [(0, 0x40), (0x40, 0x40), (0x80, 0x40), (0xC0, 0x3C)]
    for a in Array(0x02...0x0B) + Array(0x14...0x1D) { z.append((a << 7, 0x20)) }
    for a in [0x0E, 0x0F, 0x20, 0x21] { z.append((a << 7, 0x40)) }
    for a in [0x0C, 0x1E] { z.append((a << 7, 0x80)) }
    var r: [UInt8] = []
    for (a, n) in z { r += leggi(a, n) }
    return r
}
func avvisiSistema() {
    func v(_ a: Int) -> UInt8 { leggi(a, 1)[0] }
    var l: [String] = []
    if v(0x05) != 0 { l.append("MIDI Ctrl Sound e' On: la melodia suonerebbe due volte") }
    if v(0x53) != 0 { l.append("Hold Mode non e' Off: le note possono restare accese") }
    if v(0x52) != 1 { l.append("MIDI Speed non e' 1: ritardo maggiore") }
    if leggi(0x83, 2) != [0, 0] { l.append("MIDI Ctrl PC o BS e' On: cambi di scena involontari") }
    if v(0x7A) == 0 && (v(0x14 << 7) != 0x55 || v(0x15 << 7) != 0x56) { l.append("S1/S2 seguono il sistema, e li' non mandano CC86/CC87: i due pulsanti non comandano l'app") }
    if v(0x7C) == 0 { let f = [v(0x1E << 7), v(0x1E << 7 | 0x10)]; if Set(f) != [0x0B, 0x02] { l.append("il fiato segue il sistema, e li' non manda CC11 e CC2") } }
    if v(0x7D) == 0 && (v(0x20 << 7) != 0x5F || v(0x21 << 7) != 0x60) { l.append("il morso segue il sistema, e li' non manda il bend") }
    print(l.isEmpty ? "sistema: a posto (solo letto)" : "sistema, solo letto, NON corretto:\n  - " + l.joined(separator: "\n  - "))
}

// ------------------------------------------------------------- banco delle scene
/// Decisione di Nic, 02/01/2027: le scene nuove vanno nel banco 3 e non
/// sovrascrivono mai una scena esistente. Non c'e' un'opzione per forzare.
let BANCO = 3
let VUOTA = "INIT SCENE"
/// Vuota = si chiama INIT SCENE **e** ha il contenuto di fabbrica, cioe' quello
/// di almeno un'altra INIT SCENE del banco: il nome da solo non basta.
func primaLibera() -> Int {
    for p in 1...50 where nomeDi(posizione(BANCO, p)) == VUOTA {
        let s = scenaIntera(posizione(BANCO, p))
        for q in 1...50 where q != p && nomeDi(posizione(BANCO, q)) == VUOTA {
            if scenaIntera(posizione(BANCO, q)) == s { return p }
        }
    }
    esci("nessuna posizione sicuramente vuota nel banco \(BANCO)")
}
// ---------------------------------------------------------------- comandi
if da != nil || preset != nil {
    guard simula else { esci("--da e --preset valgono solo con --simula") }
    var base = 0
    if let d = da { base = posizione(d[0], d[1]) }
    else { guard (1...480).contains(preset![0]) else { esci("preset 1-480") }; base = PRESET + ((preset![0] - 1) << 14) }
    for (k, b) in scenaIntera(base).enumerated() { scrivi(IN_USO + blocchi[k].0, b) }
}
if simula { print("SIMULAZIONE: nessuna scrittura arriva all'AE-20") }

func conSistemaFermo(_ f: () -> Void) {
    let prima = sistema(); f()
    guard sistema() == prima else { esci("il sistema e' cambiato durante il comando: controllare") }
    print("sistema: identico prima e dopo (\(prima.count) byte)")
}
func prepara() {
    let m = mancanti(); m.forEach { print("  corretto: \($0.0)") }
    // mentre carica un suono l'AE-20 puo' rimettere dei valori della parte:
    // si riscrive e si rilegge dopo una pausa, finche' restano
    for _ in 0..<4 {
        for (_, o, b) in mancanti() { scrivi(IN_USO + o, b) }
        if !simula { usleep(700_000) }
        if mancanti().isEmpty { break }
    }
    let r = mancanti(); if !r.isEmpty { esci("non corretti: " + r.map { $0.0 }.joined(separator: ", ")) }
    print("scena in uso «\(nomeDi(IN_USO))»: \(richiesti.count) controlli a posto, \(m.count) corretti")
}

func esegui(_ c: [String]) {
    switch c.first ?? "" {
    case "stato":
        let m = mancanti()
        print("scena in uso «\(nomeDi(IN_USO))»: \(richiesti.count - m.count) controlli a posto su \(richiesti.count)")
        for x in m { print("  da correggere: \(x.0)") }
        for p in 2...5 where leggi(IN_USO + ((0x2F + p) << 7 | 0x18), 1)[0] != 0x40 { print("  nota: la parte \(p) e' spostata di ottava") }
        avvisiSistema()
    case "elenco":
        guard c.count == 2, let b = Int(c[1]) else { esci("elenco <banco>") }
        for p in 1...50 { print("banco \(b) pos. \(p): \(nomeDi(posizione(b, p)))") }
    case "prepara": conSistemaFermo(prepara)
    case "voci":
        conSistemaFermo {
            for (b, passo) in [(0x30, 1), (0x40, 1), (0x50, 2)] {
                let n = blocchi.first { $0.0 == b << 7 }!.1, d = leggi(IN_USO + (b << 7), n)
                for p in 1...3 {        // la parte 5 non accetta un altro effetto, e l'app non la usa
                    let a = IN_USO + ((b + p * passo) << 7)
                    // cambiando il tipo di effetto l'AE-20 ne azzera i valori poco
                    // dopo: se non coincide si riscrive
                    for _ in 0..<3 {
                        scrivi(a, d); if !simula { usleep(150_000) }
                        if leggi(a, n) == d { break }
                    }
                    guard leggi(a, n) == d else { esci("parte \(p + 1) non copiata") }
                }
            }
            print("parti 2-4: stesso suono, EQ ed effetto della parte 1")
        }
        prepara()
    case "nome":
        let t = c.dropFirst().joined(separator: " ")
        guard !t.isEmpty, t.utf8.count <= 16, t.utf8.allSatisfy({ (32...126).contains($0) }) else { esci("nome: da 1 a 16 caratteri, senza accenti") }
        conSistemaFermo {
            scrivi(IN_USO, Array(t.padding(toLength: 16, withPad: " ", startingAt: 0).utf8))
            guard nomeDi(IN_USO) == t.trimmingCharacters(in: .whitespaces) else { esci("nome non scritto") }
            print("nome: «\(t)»")
        }
    case "salva":
        guard c.count == 1 else { esci("salva non vuole posizioni: sceglie la prima vuota del banco \(BANCO)") }
        let nome = nomeDi(IN_USO)
        guard nome != VUOTA else { esci("dare prima un nome alla scena") }
        let m = mancanti(); guard m.isEmpty else { esci("scena non pronta, prima: prepara") }
        let p = primaLibera(), d = posizione(BANCO, p)
        conSistemaFermo {
            let s = scenaIntera(IN_USO)
            guard nomeDi(d) == VUOTA else { esci("la posizione \(p) non e' piu' vuota") }
            for (k, x) in s.enumerated() { scrivi(d + blocchi[k].0, x) }
            let r = scenaIntera(d)
            let diversi = zip(s, r).filter { $0 != $1 }.count
            guard diversi == 0 else { esci("rilettura: \(diversi) blocchi diversi") }
            print("salvata in banco \(BANCO) pos. \(p): «\(nomeDi(d))», riletta identica (\(s.joined().count) byte)")
        }
    case "libera": print("banco \(BANCO): prima posizione vuota \(primaLibera())")
    case "prova-vuota":     // una INIT SCENE modificata non va considerata vuota
        guard simula else { esci("solo con --simula") }
        let p = primaLibera(), d = posizione(BANCO, p) + (0x30 << 7 | 0x05)
        scrivi(d, [leggi(d, 1)[0] ^ 1]); let q = primaLibera()
        guard q != p else { esci("una scena modificata risulta vuota") }
        print("posizione \(p) modificata: saltata, si passa alla \(q)")
    case "prova-blocco":    // le scritture al sistema devono essere rifiutate
        for a in [0, 0x05, 0x14 << 7, IN_USO - 1, IN_USO + (1 << 14), UTENTE - 1, UTENTE + (600 << 14), PRESET] { guard !scrivibile(a, 1) else { esci("blocco assente") } }
        guard scrivibile(IN_USO, 1), scrivibile(UTENTE, 1), scrivibile(UTENTE + (600 << 14) - 1, 1) else { esci("blocco troppo stretto") }
        print("blocco a posto"); scrivi(0x05, [0])
    default: esci("comando sconosciuto")
    }
}
// piu' comandi in fila, separati da «+»: servono a --simula, che tiene tutto in memoria
for c in arg.split(separator: "+") { esegui(Array(c)) }

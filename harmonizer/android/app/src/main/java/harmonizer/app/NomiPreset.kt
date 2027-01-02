package harmonizer.app

/**
 * Nomi delle 290 scene preset dell'AE-20, categorie P01-P12, letti dallo
 * strumento via SysEx il 02/01/2027 e confrontati con la Scene List Roland.
 */
val NOMI_PRESET: List<List<String>> = listOf(
    listOf("AE Hard Lead", "Modulator", "ST Hard Lead", "Saws Hard Lead", "AE Harm Saw", "Classic Saw !",
        "Lyrical Lead 1", "M Rotate 1", "M Rotate 2", "UFO Synth Lead", "Harajuku Lead 1", "Jupiter AP",
        "Sentimental Ld", "Sync Lead 1", "Sync Lead 2", "Huge", "Mod Swallow", "Taking Lead", "CR Hard Lead",
        "Saws Lead Dly", "M Rotate 3", "M Rotate 4", "Saw Chord", "5th Synth Lead", "Sqr Saw Lead", "Simple
        Saw Vib", "Saw Lead KI", "Super Euro Synth", "Mild Sqr Lead", "Mild Saw Lead", "Pure Classic Saw",
        "Active Saw Lead", "Warm PW Lead"),
    listOf("Pulse Flute", "Square & Clar.", "B Soft Lead", "Reel Lead", "PM Atk Lead", "Mellow Lead", "Saw
        Soft Lead AP", "Synth Recorder 1", "Sine Lead KI", "Funk Trumpet", "Lyrical Lead 2", "M 2nd Down",
        "Overblown", "Simple Square MT", "Lyrical Lead 3", "LM Squares", "CC Atk Lead", "MT Stacked 4ths", "MT
        Stacked 4ths+", "Harajuku Lead 2", "Heard It All", "Cosmic Lead", "Synth Oboe 1", "Synth Oboe 2",
        "Forest Flute", "Trio Lead", "Late Shift", "Synth Recorder 2", "Synth Recorder 3", "Triangle Lead KI",
        "Square Lead KI", "Amusement Lead", "Warm Saw Lead", "AE Lead 1", "AE Lead 2", "LM Soft Lead"),
    listOf("Synth Stack", "Synth Strings", "Sweep Synth St", "Synth Strings KI", "JUNO Strings", "JP8
        Strings", "JP8 Reso Str", "Tuned Nz", "Healing Pad", "AE Trip 2 Mars"),
    listOf("Fat Brass", "Synth Brass", "80's Synth Brass", "Breath Brass", "Synth Flugels", "SimpleUnison
        Brs", "Poly Brass AP", "Neo Synth Brass", "Big Chord", "Synth Horn KI", "Fat Fuzz Bass", "Grinder
        Bass", "Synth Bass KI 1", "Synth Bass KI 2"),
    listOf("Soprano Sax", "Soprano Sax Vib", "Soprano K", "Alto Sax 1", "Alto Sax 1 Vib", "Pop Alto Sax",
        "Alto Sax 2", "Alto Sax 2 Vib", "Tenor Sax", "Tenor Sax Vib", "Baritone Sax", "Baritone Sax Vib",
        "Full Scale Sax", "Big Band Sax", "Full Saxes", "Flute", "Flute Vib 1", "Flute Vib 2", "Piccolo",
        "Oboe", "Oboe Vib", "Classic Clarinet", "Clarinet", "Bass Clarinet", "Bassoon", "Ocarina", "Blues
        Harmonica", "Harmonica AP", "Harmonica", "Soprano Recorder", "Alto Recorder", "Bottle Blow Dly",
        "Whistle", "AltoSaxClassicAY", "Alto Sax Pop AY", "TenorSax1 Pop AY", "Flute Vib AY", "Oboe AY", "Soft
        Oboe Vib", "Clarinet AY", "BluesHarmonicaAY"),
    listOf("Trumpet", "HM Mute Tp", "Mute Trumpet 1", "Mute Trumpet 2", "Flugel Horn", "Trombone", "French
        Horn", "Euphonium", "Tuba", "Biggie Brass", "Big Brass Band", "Soft Ac Brass", "Brass Atk", "Soft
        Trumpet", "Soft French Horn"),
    listOf("Violin Vib 1", "Violin Vib 2", "Violin Vib Soft", "Cello Vib", "Strings MT", "Strings", "Tremolo
        Str", "Small Strings", "Strings Stacc", "Pizzicato Str", "Mood Strings", "60's Strings", "Film
        Octaves", "Violin Vib AY", "Cello Vib AY"),
    listOf("Pan Flute MT", "80's PanFl Synth", "Pan Flute", "Shakuhachi 1", "Shakuhachi 2", "Shaku Bamboo",
        "Ryuteki", "Uilleann Pipes 1", "Uilleann Pipes 2", "Bag Pipes 1", "Bag Pipes 2", "Duduk Vib", "Qudi",
        "Bangdi", "Bawu 1", "Bawu 2", "Xiao 1", "Xiao 2", "Xun 1", "Xun 2", "Guanzi", "Suona 1", "Suona 2",
        "Hulusi", "Sheng", "Erhu 1", "Erhu 2", "Banhu 1", "Banhu 2", "Jinghu", "Sihu", "Matouqin 1", "Matouqin
        2", "Pipa 1", "Pipa 2", "Pipa Tremolo", "Sanxian", "Zhongruan", "Guzheng 1", "Guzheng 2", "Guzheng
        Tremolo", "Guqin", "Konghou Finger", "Konghou Pick", "Yangqin 1", "Yangqin 2", "Yangqin Tremolo",
        "Yangqin 3", "Sarangi", "Qudi AY", "Bangdi AY", "Erhu AY", "Pipa AY", "Guzheng AY"),
    listOf("Jazz Organ MT", "Rotary Organ MT", "Lord Organ", "Rotary Organ", "Full Organ Rtry", "Mad Organ",
        "Church Organ", "Puff Organ", "ItalianAccordion", "French Accordion", "Bandoneon", "Ac Pop Piano",
        "JD-800 Piano", "Harpsichord", "Celesta", "AE La Seine"),
    listOf("M Distort Split", "Dist Guitar", "Searing Guitar", "PM Jazz Guitar", "Jazz Guitar", "Clean
        Guitar", "Nylon Guitar", "Folk Guitar 1", "Folk Guitar 2", "Comp'Steel", "Acoustic Bass", "Fretless
        Bass MT", "Fretless Bass AP", "Fretless Bass", "Slap Bass AP", "Finger Bass", "Pick Bass", "Dist
        Guitar 1 AY", "Jazz Guitar AY"),
    listOf("Jazz Scat", "PM Voice", "Voice Doos", "Choir", "JD80 SoftVox", "Synth Voice", "Voice Strings",
        "VP-330 Choir", "Analog Voice", "A E I O SynVoice", "Oohs Chord", "Voc.Robot", "Voc.5th Stack",
        "Voc.Saw", "Voc.Noise", "Voc.VP-330"),
    listOf("Timpani", "Steel Drums 1", "Steel Drums 2", "Vibraphone 1", "Vibraphone 2", "Marimba",
        "Xylophone", "Glockenspiel 1", "Glockenspiel 2", "Tubular Bells", "Melodic Tom", "Standard Kit",
        "Orchestra Kit", "Pop Kit Lim", "TR-808 comp", "TR-909 comp", "TR-707&727 comp", "CR-78 comp", "90's
        Kit comp", "80's Kit comp", "SFX Kit"),
)

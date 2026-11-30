// core/g2p_pt.h — Brazilian Portuguese grapheme-to-phoneme (text -> IPA).
//
// Pure-C++ MIT implementation for Kokoro-82M (pf_dora, pm_alex, pm_santa) on Android
// without GPLv3 espeak-ng dependencies. Handles Portuguese orthography, stress rules,
// nasal vowels, palatalization (ti/di -> tʃi/dʒi), lh/nh, r/rr, and coda l -> w.

#pragma once

#include <cctype>
#include <string>
#include <vector>

namespace g2p_pt {

namespace detail {

inline bool is_ascii_alpha(unsigned char c) {
    return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
}

// Decode UTF-8 string into lowercase Unicode codepoints.
inline std::vector<uint32_t> to_lower_codepoints(const std::string& s) {
    std::vector<uint32_t> cps;
    cps.reserve(s.size());
    size_t i = 0;
    while (i < s.size()) {
        unsigned char c = static_cast<unsigned char>(s[i]);
        uint32_t cp = 0;
        if (c < 0x80) {
            cp = (c >= 'A' && c <= 'Z') ? (c + 32) : c;
            i += 1;
        } else if ((c & 0xE0) == 0xC0 && i + 1 < s.size()) {
            cp = ((c & 0x1F) << 6) | (static_cast<unsigned char>(s[i + 1]) & 0x3F);
            // Latin-1 uppercase accented A-grave..U-diaeresis (0xC0..0xDD) -> lowercase (+0x20)
            if (cp >= 0xC0 && cp <= 0xDE && cp != 0xD7) cp += 0x20;
            i += 2;
        } else if ((c & 0xF0) == 0xE0 && i + 2 < s.size()) {
            cp = ((c & 0x0F) << 12) |
                 ((static_cast<unsigned char>(s[i + 1]) & 0x3F) << 6) |
                 (static_cast<unsigned char>(s[i + 2]) & 0x3F);
            i += 3;
        } else {
            i += 1;
            continue;
        }
        cps.push_back(cp);
    }
    return cps;
}

inline bool is_vowel(uint32_t cp) {
    switch (cp) {
        case 'a': case 'e': case 'i': case 'o': case 'u':
        case 0xE1: case 0xE0: case 0xE2: case 0xE3: // á à â ã
        case 0xE9: case 0xEA:                       // é ê
        case 0xED:                                  // í
        case 0xF3: case 0xF4: case 0xF5:            // ó ô õ
        case 0xFA: case 0xFC:                       // ú ü
            return true;
        default:
            return false;
    }
}

inline bool has_acute_or_circumflex(uint32_t cp) {
    switch (cp) {
        case 0xE1: case 0xE0: case 0xE2: // á à â
        case 0xE9: case 0xEA:            // é ê
        case 0xED:                       // í
        case 0xF3: case 0xF4:            // ó ô
        case 0xFA:                       // ú
            return true;
        default:
            return false;
    }
}

inline std::string word_to_ipa(const std::vector<uint32_t>& w) {
    if (w.empty()) return "";
    const size_t n = w.size();
    std::string out;
    out.reserve(n * 2);

    // Determine primary stressed vowel index (approximate PT-BR rules)
    int stress_pos = -1;
    for (size_t i = 0; i < n; ++i) {
        if (has_acute_or_circumflex(w[i]) || w[i] == 0xE3 || w[i] == 0xF5) {
            stress_pos = static_cast<int>(i);
        }
    }
    if (stress_pos < 0) {
        // Oxítona if ending in r, l, z, x, i, u, im, um, om, ns
        uint32_t last = w.back();
        bool oxitona = (last == 'r' || last == 'l' || last == 'z' || last == 'x' ||
                        last == 'i' || last == 'u');
        int vowel_count = 0;
        int last_v = -1;
        int prev_v = -1;
        for (size_t i = 0; i < n; ++i) {
            if (is_vowel(w[i])) {
                prev_v = last_v;
                last_v = static_cast<int>(i);
                vowel_count++;
            }
        }
        if (vowel_count == 1) stress_pos = last_v;
        else if (oxitona) stress_pos = last_v;
        else stress_pos = (prev_v >= 0) ? prev_v : last_v;
    }

    for (size_t i = 0; i < n; ++i) {
        uint32_t c = w[i];
        uint32_t prev = (i > 0) ? w[i - 1] : 0;
        uint32_t next = (i + 1 < n) ? w[i + 1] : 0;
        uint32_t next2 = (i + 2 < n) ? w[i + 2] : 0;

        if (static_cast<int>(i) == stress_pos) {
            out += "\xCB\x88"; // ˈ
        }

        // Vowels & nasalization
        if (is_vowel(c)) {
            bool nasal = (c == 0xE3 || c == 0xF5) ||
                         ((next == 'm' || next == 'n') && (i + 2 == n || !is_vowel(next2)));
            switch (c) {
                case 'a': case 0xE1: case 0xE0:
                    out += nasal ? "\xC9\x90\xCC\x83" : "a"; break; // ɐ̃ / a
                case 0xE2: case 0xE3: // â ã
                    out += nasal ? "\xC9\x90\xCC\x83" : "\xC9\x90"; break; // ɐ̃ / ɐ
                case 'e':
                    if (nasal) out += "e\xCC\x83";
                    else if (i + 1 == n && static_cast<int>(i) != stress_pos) out += "\xC9\xAA"; // ɪ
                    else out += "e";
                    break;
                case 0xE9: out += "\xC9\x9B"; break; // é -> ɛ
                case 0xEA: out += nasal ? "e\xCC\x83" : "e"; break; // ê -> e
                case 'i': case 0xED:
                    out += nasal ? "i\xCC\x83" : "i"; break;
                case 'o':
                    if (nasal) out += "o\xCC\x83";
                    else if (i + 1 == n && static_cast<int>(i) != stress_pos) out += "\xCA\x8A"; // ʊ
                    else out += "o";
                    break;
                case 0xF3: out += "\xC9\x94"; break; // ó -> ɔ
                case 0xF4: case 0xF5: // ô õ
                    out += nasal ? "o\xCC\x83" : "o"; break;
                case 'u': case 0xFA: case 0xFC:
                    // silent u in qu/gu before e/i
                    if ((prev == 'q' || prev == 'g') && (next == 'e' || next == 'i' || next == 0xE9 || next == 0xEA || next == 0xED)) {
                        continue;
                    }
                    out += nasal ? "u\xCC\x83" : "u";
                    break;
                default: break;
            }
            if (nasal && (next == 'm' || next == 'n') && (i + 2 == n || !is_vowel(next2))) {
                i++; // consume coda nasal consonant
            }
            continue;
        }

        // Consonants
        switch (c) {
            case 'b': out += "b"; break;
            case 'c':
                if (next == 'h') { out += "\xCA\x83"; i++; } // ch -> ʃ
                else if (next == 'e' || next == 'i' || next == 0xE9 || next == 0xEA || next == 0xED) out += "s";
                else out += "k";
                break;
            case 0xE7: out += "s"; break; // ç -> s
            case 'd':
                if (next == 'i' || next == 0xED || (next == 'e' && i + 2 == n && static_cast<int>(i + 1) != stress_pos)) {
                    out += "d\xCA\x92"; // dʒ
                } else {
                    out += "d";
                }
                break;
            case 'f': out += "f"; break;
            case 'g':
                if (next == 'e' || next == 'i' || next == 0xE9 || next == 0xEA || next == 0xED) out += "\xCA\x92"; // ʒ
                else out += "\xC9\xA1"; // ɡ
                break;
            case 'h': break; // silent
            case 'j': out += "\xCA\x92"; break; // ʒ
            case 'k': out += "k"; break;
            case 'l':
                if (next == 'h') { out += "\xCA\x8E"; i++; } // lh -> ʎ
                else if (i + 1 == n || !is_vowel(next)) out += "w"; // coda l -> w
                else out += "l";
                break;
            case 'm': out += "m"; break;
            case 'n':
                if (next == 'h') { out += "\xC9\xB2"; i++; } // nh -> ɲ
                else out += "n";
                break;
            case 'p': out += "p"; break;
            case 'q': out += "k"; break;
            case 'r':
                if (next == 'r') { out += "\xCA\x81"; i++; } // rr -> ʁ
                else if (i == 0 || !is_vowel(prev)) out += "\xCA\x81"; // initial/post-C r -> ʁ
                else out += "\xC9\xBE"; // intervocalic r -> ɾ
                break;
            case 's':
                if (next == 's') { out += "s"; i++; }
                else if (i > 0 && is_vowel(prev) && is_vowel(next)) out += "z";
                else out += "s";
                break;
            case 't':
                if (next == 'i' || next == 0xED || (next == 'e' && i + 2 == n && static_cast<int>(i + 1) != stress_pos)) {
                    out += "t\xCA\x83"; // tʃ
                } else {
                    out += "t";
                }
                break;
            case 'v': out += "v"; break;
            case 'w': out += "w"; break;
            case 'x':
                if (i == 0) out += "\xCA\x83";
                else out += "ks";
                break;
            case 'y': out += "i"; break;
            case 'z': out += (i + 1 == n) ? "s" : "z"; break;
            default: break;
        }
    }
    return out;
}

} // namespace detail

inline std::string text_to_ipa(const std::string& text, bool tts_punctuation = true) {
    auto cps = detail::to_lower_codepoints(text);
    std::string out;
    out.reserve(text.size() * 2);
    std::vector<uint32_t> word;
    auto flush_word = [&]() {
        if (!word.empty()) {
            if (!out.empty() && out.back() != ' ') out += ' ';
            out += detail::word_to_ipa(word);
            word.clear();
        }
    };
    for (uint32_t cp : cps) {
        if (detail::is_vowel(cp) || (cp < 128 && detail::is_ascii_alpha(static_cast<unsigned char>(cp))) || cp == 0xE7) {
            word.push_back(cp);
        } else {
            flush_word();
            if (tts_punctuation && (cp == '.' || cp == ',' || cp == ';' || cp == ':' || cp == '!' || cp == '?')) {
                out += static_cast<char>(cp);
            } else if (cp == ' ' || cp == '\n' || cp == '\t') {
                if (!out.empty() && out.back() != ' ') out += ' ';
            }
        }
    }
    flush_word();
    return out;
}

} // namespace g2p_pt

/*
Problem 23: Encode and Decode Strings  [Arrays & Hashing | Medium]
LeetCode: 271 - https://leetcode.com/problems/encode-and-decode-strings/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design an algorithm to encode a list of strings to a single string. The encoded
string is then sent over the network and decoded back to the original list of
strings. Implement `encode(List<String>)` -> String and `decode(String)` ->
List<String>. The strings may contain any of the 256 valid ASCII characters
(including digits, delimiters, and even non-printable characters), so your codec
must work for an arbitrary alphabet and must round-trip exactly.

Constraints:
- 0 <= strs.length < 100
- 0 <= strs[i].length < 200
- strs[i] contains any possible characters out of 256 valid ASCII characters
- Do NOT use class-level/global state to cheat; encode/decode must be machine-independent

Example:
  Input:  ["lint","code"]
  Encoded (length-prefixed): "4#lint4#code"
  Decoded: ["lint","code"]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A tempting naive idea is to join strings with a special separator like a comma or
a non-printable character and split on it during decode. The fatal flaw: strings
can contain ANY character, including whatever delimiter you pick, so splitting
becomes ambiguous and the round-trip breaks. Escaping the delimiter is possible
but fiddly and error-prone.

--- OPTIMAL (how I'd explain it in an interview) ---
Use length-prefix (chunked) encoding, which sidesteps the delimiter-collision
problem entirely. For each string, write its length, a sentinel character such as
'#' to mark the end of the length digits, then the raw string bytes. During decode
we read digits until the '#', parse the length L, then slurp exactly L characters
as the next string regardless of their content. Because we always know exactly how
many characters to read, no character is ever "special" inside the payload.
*/

import java.util.*;

class EncodeAndDecodeStrings {

    // Encodes a list of strings to a single string using length-prefix framing.
    public String encode(List<String> strs) {
        StringBuilder sb = new StringBuilder();
        for (String s : strs) {
            // <length>#<raw string>  -> length tells decoder exactly how many chars follow.
            sb.append(s.length()).append('#').append(s);
        }
        return sb.toString();
    }

    // Decodes the single string back into the original list of strings.
    public List<String> decode(String s) {
        List<String> res = new ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            // Read digits up to the '#' delimiter to recover the length.
            int j = i;
            while (s.charAt(j) != '#') j++;
            int len = Integer.parseInt(s.substring(i, j));
            // Skip the '#', then take exactly `len` characters as the next string.
            int start = j + 1;
            res.add(s.substring(start, start + len));
            i = start + len;   // advance past this chunk
        }
        return res;
    }

    public static void main(String[] args) {
        EncodeAndDecodeStrings codec = new EncodeAndDecodeStrings();
        List<String> in = Arrays.asList("lint", "code", "he#llo", "");
        String enc = codec.encode(in);
        System.out.println("Encoded: " + enc);            // 4#lint4#code6#he#llo0#
        System.out.println("Decoded: " + codec.decode(enc)); // [lint, code, he#llo, ]
    }
}

/* COMPLEXITY: Time O(N) total chars for both encode and decode, Space O(N).
   TIPS/GOTCHAS: Never split on a fixed delimiter (it can appear in data). Length-prefix handles empty strings and any character. */

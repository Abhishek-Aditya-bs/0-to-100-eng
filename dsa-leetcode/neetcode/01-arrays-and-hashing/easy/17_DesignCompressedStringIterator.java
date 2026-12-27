/*
Problem 17: Design Compressed String Iterator  [Arrays & Hashing | Easy]
LeetCode: 604 - https://leetcode.com/problems/design-compressed-string-iterator/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design and implement a data structure for a compressed string iterator. The given
compressed string is in run-length form: each character is followed by a positive
integer count of how many times it repeats (e.g. "L1e2t1C1o1d1e1" decompresses to
"Leetcode", "x5" -> "xxxxx"). Implement StringIterator:
  - StringIterator(String compressedString)
  - char next()    returns the next uncompressed character, or a white space ' '
                   if there are no more characters.
  - boolean hasNext() returns true if there are remaining characters, else false.

Constraints:
- 1 <= compressedString.length <= 1000.
- compressedString is valid run-length: each letter followed by a count >= 1.
- next/hasNext may be called up to ~100 times.

Example:
  StringIterator it = new StringIterator("L1e2t1C1o1d1e1");
  it.next();    // 'L'
  it.next();    // 'e'
  it.next();    // 'e'
  it.next();    // 't'
  it.next();    // 'C'  ... it.hasNext() stays true until "Leetcode" exhausted

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach fully decompresses the string up front into a plain expanded string
(or list) and keeps a pointer. next() returns the char at the pointer and advances;
hasNext() checks the pointer against the length. It is simple, but a count like "a1000000"
forces us to materialize a million characters, costing O(total expanded length) time and
memory even if the caller only ever asks for a few characters. That blows up on large counts.

--- OPTIMAL (how I'd explain it in an interview) ---
Parse lazily and never expand. Keep the compressed string plus an index ptr into it, and
a (current character, remaining count) pair for the run we're currently emitting. next()
checks hasNext(); if the current run is empty it parses the next "char + number" segment
from ptr. It then emits the current char and decrements the remaining count. hasNext()
returns true if either the current run still has chars or there are more segments to parse.
This uses O(1) extra space beyond the input and each next()/hasNext() is amortized O(1)
(parsing digits is bounded by the input size, not the expanded size).
*/

class StringIterator {
    private final String s;     // the compressed string
    private int ptr;            // index of the next unparsed segment in s
    private char curChar;       // character of the run we're currently emitting
    private int curCount;       // remaining repeats of curChar still to emit

    public StringIterator(String compressedString) {
        this.s = compressedString;
        this.ptr = 0;
        this.curChar = ' ';
        this.curCount = 0;      // no active run yet; will be parsed on demand
    }

    public char next() {
        if (!hasNext()) return ' ';   // spec: return a space when exhausted
        if (curCount == 0) {
            // Current run is used up; parse the next "letter + number" segment.
            curChar = s.charAt(ptr++);
            int num = 0;
            // Accumulate the multi-digit count following the letter.
            while (ptr < s.length() && Character.isDigit(s.charAt(ptr))) {
                num = num * 10 + (s.charAt(ptr) - '0');
                ptr++;
            }
            curCount = num;
        }
        curCount--;             // consume one occurrence of the current char
        return curChar;
    }

    public boolean hasNext() {
        // More to emit if the current run still has chars OR more segments remain.
        return curCount > 0 || ptr < s.length();
    }

    public static void main(String[] args) {
        StringIterator it = new StringIterator("L1e2t1C1o1d1e1"); // -> "Leetcode"
        StringBuilder out = new StringBuilder();
        while (it.hasNext()) out.append(it.next());
        System.out.println(out);          // Leetcode
        System.out.println(it.next());    // ' ' (exhausted -> space)
        System.out.println(it.hasNext()); // false

        // Large count handled lazily without expansion.
        StringIterator big = new StringIterator("x5a3");
        System.out.print("first 3: ");
        System.out.print(big.next());     // x
        System.out.print(big.next());     // x
        System.out.println(big.next());   // x
    }
}

/* COMPLEXITY: Time O(1) amortized per next()/hasNext(), Space O(1) beyond the input.
   TIPS/GOTCHAS: Parse lazily (never decompress) so huge counts like "a1000000" are cheap;
   counts can be multi-digit, and next() must return ' ' (not throw) when exhausted. */

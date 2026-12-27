/*
Problem 22: Roman to Integer  [Math & Geometry | Easy]
LeetCode: 13 - https://leetcode.com/problems/roman-to-integer/

--- PROBLEM STATEMENT ---
Roman numerals are represented by seven symbols: I=1, V=5, X=10, L=50, C=100, D=500, M=1000.
Numbers are usually written largest-to-smallest left to right and summed. But six subtractive
cases exist where a smaller symbol precedes a larger one and is subtracted:
  - I before V (4) and X (9)
  - X before L (40) and C (90)
  - C before D (400) and M (900)
Given a roman numeral string s, convert it to an integer.

Constraints:
  - 1 <= s.length <= 15
  - s contains only the characters ('I', 'V', 'X', 'L', 'C', 'D', 'M')
  - s is guaranteed to be a valid roman numeral in the range [1, 3999].

Example:
  Input:  s = "MCMXCIV"
  Output: 1994   (M=1000, CM=900, XC=90, IV=4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to scan the string while explicitly pattern-matching the six two-character
subtractive combinations ("IV", "IX", "XL", "XC", "CD", "CM") first, consuming two characters and
adding their value, otherwise consuming one character. This needs a lookup table for both the six
pairs and the seven singles plus careful index advancement. It is O(n) time but verbose and easy
to get wrong on boundary indices; the dictionary of pairs is extra bookkeeping we can avoid.

--- OPTIMAL (how I'd explain it in an interview) ---
The clean insight: in a valid roman numeral, a symbol is subtracted exactly when its value is
strictly less than the value of the symbol immediately to its right; otherwise it is added. So I
make one left-to-right pass with a value map for the 7 symbols. For each character I compare its
value to the next character's value: if current < next, subtract it; else add it. This single rule
handles all six subtractive cases automatically without a special pair table. O(n) time, O(1) space.
*/

class RomanToInteger {

    public int romanToInt(String s) {
        // Map each roman symbol to its integer value via a fixed-size lookup.
        // Using a switch keeps it O(1) per character with no allocation.
        int total = 0;
        int n = s.length();

        for (int i = 0; i < n; i++) {
            int cur = value(s.charAt(i));
            // If a smaller numeral precedes a larger one, it is subtractive (e.g. IV, CM).
            if (i + 1 < n && cur < value(s.charAt(i + 1))) {
                total -= cur;   // subtract this symbol
            } else {
                total += cur;   // normal additive case
            }
        }
        return total;
    }

    // Single-symbol value lookup.
    private int value(char c) {
        switch (c) {
            case 'I': return 1;
            case 'V': return 5;
            case 'X': return 10;
            case 'L': return 50;
            case 'C': return 100;
            case 'D': return 500;
            case 'M': return 1000;
            default:  return 0; // unreachable for valid input
        }
    }

    public static void main(String[] args) {
        RomanToInteger sol = new RomanToInteger();

        System.out.println(sol.romanToInt("III"));      // Expected: 3
        System.out.println(sol.romanToInt("LVIII"));    // Expected: 58 (L=50, V=5, III=3)
        System.out.println(sol.romanToInt("MCMXCIV"));  // Expected: 1994
    }
}

/* COMPLEXITY: Time O(n), Space O(1). TIPS/GOTCHAS: The whole trick is "subtract if current < next,
   else add" — this auto-handles IV/IX/XL/XC/CD/CM without enumerating the pairs. Guard the i+1 bounds. */

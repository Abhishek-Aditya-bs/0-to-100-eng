/*
Problem 10: Integer to Roman  [Math & Geometry | Medium]
LeetCode: 12 - https://leetcode.com/problems/integer-to-roman/

--- PROBLEM STATEMENT ---
Convert an integer to a Roman numeral. Roman symbols: I=1, V=5, X=10, L=50, C=100, D=500,
M=1000. Numbers are written largest-to-smallest left-to-right, except six subtractive cases:
IV=4, IX=9, XL=40, XC=90, CD=400, CM=900.
Constraints: 1 <= num <= 3999.
Example:
  Input:  num = 1994
  Output: "MCMXCIV"   (M=1000, CM=900, XC=90, IV=4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach handles each decimal place (thousands, hundreds, tens, units) with a big
switch/if-chain that maps every digit 0..9 to its Roman string for that place value. This works
and is O(1), but it's verbose and easy to get wrong on the subtractive forms (4, 9, 40, ...),
requiring four separate hard-coded lookup tables.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a greedy table that lists all values (including the six subtractive combos) in descending
order: 1000=M, 900=CM, 500=D, 400=CD, 100=C, 90=XC, 50=L, 40=XL, 10=X, 9=IX, 5=V, 4=IV, 1=I.
Walk the table; for each value, append its symbol while it fits into the remaining number,
subtracting as you go. Because the subtractive pairs are entries in the table, this single loop
handles every case. The number is bounded by 3999, so it runs in O(1) time and space.
*/

class IntegerToRoman {

    // Values and their symbols in strict descending order, subtractive pairs included.
    private static final int[] VALUES = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
    private static final String[] SYMBOLS = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};

    public String intToRoman(int num) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < VALUES.length; i++) {
            // Append the current symbol as many times as it fits into num.
            while (num >= VALUES[i]) {
                sb.append(SYMBOLS[i]);
                num -= VALUES[i];
            }
            if (num == 0) break; // nothing left to convert
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        IntegerToRoman sol = new IntegerToRoman();

        System.out.println(sol.intToRoman(1994)); // MCMXCIV
        System.out.println(sol.intToRoman(58));   // LVIII
        System.out.println(sol.intToRoman(3749)); // MMMDCCXLIX
    }
}

/* COMPLEXITY: Time O(1) (num <= 3999, bounded symbol count), Space O(1).
   TIPS/GOTCHAS: Put the six subtractive pairs (CM, CD, XC, XL, IX, IV) directly in the table so
   the greedy loop handles 4/9/40/... automatically. Table MUST be sorted descending by value. */

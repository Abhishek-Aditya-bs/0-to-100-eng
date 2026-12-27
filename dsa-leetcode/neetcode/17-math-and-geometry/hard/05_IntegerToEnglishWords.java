/*
Problem 05: Integer to English Words  [Math & Geometry | Hard]
LeetCode: 273 - https://leetcode.com/problems/integer-to-english-words/

--- PROBLEM STATEMENT ---
Convert a non-negative integer num to its English words representation.

Constraints:
  0 <= num <= 2^31 - 1   (0 .. 2147483647)

Example:
  Input:  num = 1234567
  Output: "One Million Two Hundred Thirty Four Thousand Five Hundred Sixty Seven"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There isn't really a "search" brute force here; the naive idea is a giant if/else
ladder that special-cases magnitudes and number ranges ad hoc. It technically runs in
O(1) since the input is bounded by 2^31, but it is error-prone, hard to read, and
tends to mishandle the spacing, the "zero" case, and the boundary at exactly 0.

--- OPTIMAL (how I'd explain it in an interview) ---
English number names are structured in groups of three digits separated by the scale
words Thousand, Million, Billion. So I write one helper that converts any number 0..999
into words (handling the hundreds digit plus the 1..99 part with lookup tables for
ones/teens/tens), then process the input in 3-digit chunks from least significant to
most, appending the right scale word for each non-zero chunk. Trim trailing spaces and
special-case 0 -> "Zero". This is O(1) because the value is bounded.
*/

class IntegerToEnglishWords {

    // Lookup tables for the irregular English number words.
    private static final String[] BELOW_TWENTY = {
            "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
            "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
            "Seventeen", "Eighteen", "Nineteen"
    };
    private static final String[] TENS = {
            "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    };
    private static final String[] THOUSANDS = {"", "Thousand", "Million", "Billion"};

    public String numberToWords(int num) {
        if (num == 0) return "Zero"; // the only case that produces a standalone word for 0

        StringBuilder sb = new StringBuilder();
        int groupIndex = 0; // 0 -> ones, 1 -> thousand, 2 -> million, 3 -> billion
        while (num > 0) {
            int chunk = num % 1000; // take the least-significant 3-digit group
            if (chunk != 0) {
                // Prepend this group's words plus its scale word.
                String words = threeDigitsToWords(chunk);
                String scale = THOUSANDS[groupIndex].isEmpty() ? "" : " " + THOUSANDS[groupIndex];
                String piece = words + scale;
                sb.insert(0, sb.length() == 0 ? piece : piece + " ");
            }
            num /= 1000;     // drop the processed group
            groupIndex++;    // move to the next higher scale
        }
        return sb.toString().trim();
    }

    // Convert a value in [1, 999] to words, e.g. 123 -> "One Hundred Twenty Three".
    private String threeDigitsToWords(int n) {
        StringBuilder sb = new StringBuilder();
        if (n >= 100) {
            sb.append(BELOW_TWENTY[n / 100]).append(" Hundred"); // hundreds digit
            n %= 100;
            if (n > 0) sb.append(" ");
        }
        if (n >= 20) {
            sb.append(TENS[n / 10]); // tens word
            n %= 10;
            if (n > 0) sb.append(" ").append(BELOW_TWENTY[n]); // trailing ones digit
        } else if (n > 0) {
            sb.append(BELOW_TWENTY[n]); // 1..19 handled directly
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        IntegerToEnglishWords s = new IntegerToEnglishWords();
        System.out.println(s.numberToWords(0));        // Zero
        System.out.println(s.numberToWords(123));      // One Hundred Twenty Three
        System.out.println(s.numberToWords(1234567));  // One Million Two Hundred Thirty Four Thousand Five Hundred Sixty Seven
        System.out.println(s.numberToWords(2147483647)); // Two Billion One Hundred Forty Seven Million Four Hundred Eighty Three Thousand Six Hundred Forty Seven
    }
}

/* COMPLEXITY: Time O(1) (input bounded by 2^31), Space O(1).
   TIPS/GOTCHAS: Special-case 0 -> "Zero" up front. Use lookup tables for teens/tens to avoid
   off-by-one word errors, and carefully manage spacing so there are no double/trailing spaces. */

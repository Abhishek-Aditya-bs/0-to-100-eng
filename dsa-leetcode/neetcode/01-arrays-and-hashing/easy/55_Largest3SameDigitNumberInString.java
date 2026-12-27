/*
Problem 55: Largest 3-Same-Digit Number in String  [Arrays & Hashing | Easy]
LeetCode: 2264 - https://leetcode.com/problems/largest-3-same-digit-number-in-string/

--- PROBLEM STATEMENT ---
You are given a string `num` representing a large integer. An integer is "good" if
it is a length-3 substring of `num` consisting of only ONE unique digit (e.g. "777").
Return the maximum good integer as a string, or "" if no good integer exists.
Note: leading zeros are allowed (so "000" is a valid good integer).

Constraints:
- 3 <= num.length <= 100
- num consists only of digits.

Example:
  Input:  num = "6777133339"
  Output: "777"        (good integers are "777" and "333"; "777" is larger)
  Input:  num = "2300019" -> "000"
  Input:  num = "42352338" -> ""

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
I could generate every length-3 substring by sliding a window, check whether all
three characters are equal, and if so compare it against the best answer found so far,
keeping the lexicographically/numerically largest. Since all candidates have equal
length, numeric and string comparison agree. This is a single pass but I describe it
as the "check every window" idea. Time O(n), Space O(1) — already pretty good.

--- OPTIMAL (how I'd explain it in an interview) ---
The clean version is the same single sweep: walk i from 0 to n-3, and whenever
num[i]==num[i+1]==num[i+2] I have a candidate triple. Among all candidates I just keep
the one with the largest digit character (a single char comparison suffices because the
biggest digit gives the biggest 3-same-digit number). Track the best digit seen; if none
found, return "". O(n) time, O(1) extra space.
*/

class Largest3SameDigitNumberInString {

    static String largestGoodInteger(String num) {
        char best = 0;                              // '\0' sentinel: no good integer found yet
        // Slide a window of size 3 across the string.
        for (int i = 0; i + 2 < num.length(); i++) {
            char c = num.charAt(i);                 // candidate digit
            // If the next two characters also equal c, we have a "good" triple ccc.
            if (num.charAt(i + 1) == c && num.charAt(i + 2) == c) {
                if (c > best) best = c;             // keep the largest digit -> largest number
            }
        }
        // No triple found: return empty string. Otherwise repeat the best digit 3 times.
        return best == 0 ? "" : ("" + best + best + best);
    }

    public static void main(String[] args) {
        System.out.println(largestGoodInteger("6777133339")); // 777
        System.out.println(largestGoodInteger("2300019"));    // 000
        System.out.println("[" + largestGoodInteger("42352338") + "]"); // []
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: "000" is valid (leading zeros allowed);
   comparing single digit chars is enough since all candidates are length 3. */

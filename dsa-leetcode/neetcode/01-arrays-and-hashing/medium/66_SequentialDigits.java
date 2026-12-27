/*
Problem 66: Sequential Digits  [Arrays & Hashing | Medium]
LeetCode: 1291 - https://leetcode.com/problems/sequential-digits/

--- PROBLEM STATEMENT ---
An integer has SEQUENTIAL digits if and only if each digit is one more than the previous digit.
Return a SORTED list of all integers in the inclusive range [low, high] that have sequential
digits.
Constraints: 10 <= low <= high <= 10^9.

Worked example:
    Input:  low = 100, high = 300
    Output: [123, 234]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Iterate every integer from low to high, and for each one walk its digits checking that every
digit is exactly one greater than the prior digit; collect the ones that qualify. With high up to
10^9 this loops up to a billion times, which is far too slow even though the digit check is cheap.

--- OPTIMAL (how I'd explain it in an interview) ---
There are only a handful of sequential-digit numbers total. They are all substrings of the fixed
string "123456789" (e.g. "12","123",...,"6789"). I slide a window of every possible length 2..9
across that string, parse each window into an integer, and keep the ones falling in [low, high].
Generating them in increasing length and left-to-right order already yields sorted output.
*/

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

class SequentialDigits {

    public List<Integer> sequentialDigits(int low, int high) {
        String digits = "123456789"; // all sequential digit chains live inside this string
        List<Integer> result = new ArrayList<>();

        // window length from 2 (smallest >= 10) up to 9 (the full string)
        for (int len = 2; len <= 9; len++) {
            for (int start = 0; start + len <= digits.length(); start++) {
                int num = Integer.parseInt(digits.substring(start, start + len));
                if (num >= low && num <= high) {
                    result.add(num);
                }
            }
        }
        Collections.sort(result); // already mostly ordered; sort to be safe across lengths
        return result;
    }

    public static void main(String[] args) {
        SequentialDigits s = new SequentialDigits();
        System.out.println(s.sequentialDigits(100, 300));   // [123, 234]
        System.out.println(s.sequentialDigits(1000, 13000)); // [1234, 2345, 3456, 4567, 5678, 6789, 12345]
    }
}

/* COMPLEXITY: Time O(1) (at most ~36 candidate numbers, constant work). Space O(1) aside from output.
   TIPS/GOTCHAS: Only 36 sequential numbers exist total; enumerating substrings of "123456789"
   beats scanning the range. Increasing length then left-to-right gives near-sorted order. */

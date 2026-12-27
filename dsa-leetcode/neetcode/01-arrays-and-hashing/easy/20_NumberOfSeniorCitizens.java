/*
Problem 20: Number of Senior Citizens  [Arrays & Hashing | Easy]
LeetCode: 2678 - https://leetcode.com/problems/number-of-senior-citizens/

--- PROBLEM STATEMENT ---
You are given a 0-indexed array of strings `details`. Each element is a passenger
record compressed into a string of length 15 with the following layout:
  - indices 0..9  : the 10-digit phone number
  - index 10      : the gender ('M' or 'F')
  - indices 11..12: the age (two digits)
  - indices 13..14: the seat number
Return the number of passengers who are STRICTLY more than 60 years old.

Constraints:
  - 1 <= details.length <= 100
  - details[i].length == 15
  - Each record follows the format described above; ages are valid two-digit numbers.

Example:
  Input:  details = ["7868190130M7522","5303914400F9211","9273338290F4010"]
  Output: 2
  Explanation: Ages are 75, 92, 40. Two of them (75 and 92) are over 60.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each record I'd substring out the age portion (indices 11 to 12), parse it into an
integer, and compare it to 60, incrementing a counter when it's greater. There isn't
really a "naive vs optimal" gap here since we must look at every record once. The only
inefficiency to avoid is parsing the whole 15-char string or doing string compares;
substring+parse is O(1) per record, so total time is O(n) with O(1) extra space.

--- OPTIMAL (how I'd explain it in an interview) ---
The key realization is the age always lives at fixed positions 11 and 12, so I never
need to scan the string. I extract the two age digits directly via charAt(11) and
charAt(12), convert each from its ASCII code by subtracting '0', and form the number as
tens*10 + ones. If that value is > 60 I count it. This avoids allocating substrings and
runs in a single O(n) pass with O(1) memory.
*/

class NumberOfSeniorCitizens {

    public int countSeniors(String[] details) {
        int count = 0; // number of passengers strictly older than 60

        for (String d : details) {
            // Age sits at fixed indices 11 (tens) and 12 (ones). Convert chars to digits
            // by subtracting '0' (ASCII arithmetic) so we avoid creating substrings.
            int age = (d.charAt(11) - '0') * 10 + (d.charAt(12) - '0');

            if (age > 60) { // strictly greater than 60 counts as a senior here
                count++;
            }
        }

        return count;
    }

    public static void main(String[] args) {
        NumberOfSeniorCitizens s = new NumberOfSeniorCitizens();
        System.out.println(s.countSeniors(
            new String[]{"7868190130M7522", "5303914400F9211", "9273338290F4010"})); // 2
        System.out.println(s.countSeniors(
            new String[]{"1313579440F2036", "2921522980M5644"})); // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Age is at fixed indices 11-12; use
   charAt and subtract '0' instead of substring+parseInt for speed. The bound is STRICT
   (> 60, not >= 60). */

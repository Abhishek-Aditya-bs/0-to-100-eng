/*
Problem 03: Minimum Length of String After Operations  [Greedy | Medium]
LeetCode: 3223 - https://leetcode.com/problems/minimum-length-of-string-after-operations/

--- PROBLEM STATEMENT ---
You are given a string s. Repeatedly you may pick an index i such that there is at least one
character equal to s[i] to its LEFT and at least one equal to s[i] to its RIGHT. The operation
deletes the closest matching character to the left of i AND the closest matching character to
the right of i. Return the minimum possible length of s after any number of operations.
Constraints: 1 <= s.length <= 2*10^5, lowercase English letters.
Example:
  Input:  s = "aaabaa"
  Output: 2
  (each operation removes two equal chars around a chosen one; we can shrink to length 2)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate: repeatedly search for any valid index that has a matching char on both sides,
perform the deletion of the two nearest matches, and rebuild the string, looping until no
operation is possible. Each operation is an O(n) scan and there can be O(n) operations, so
this is O(n^2) time, too slow for n up to 2*10^5, and the simulation logic is fiddly.

--- OPTIMAL (how I'd explain it in an interview) ---
Each operation removes exactly two occurrences of one character at a time, and a character
can be reduced only while it still has a matching neighbor on each side. So per distinct
character we keep removing pairs until 1 or 2 copies remain: if its count is odd, exactly 1
survives; if even, exactly 2 survive (you can't remove the final pair because there'd be no
char left between them to act as the pivot). So count each letter's frequency and sum
(count odd ? 1 : 2) over letters that appear. This is a single O(n) frequency pass.
*/

class MinimumLengthOfStringAfterOperations {

    public int minimumLength(String s) {
        int[] freq = new int[26];
        for (char c : s.toCharArray()) freq[c - 'a']++; // count each letter

        int total = 0;
        for (int f : freq) {
            if (f == 0) continue;
            // Odd count collapses to 1 leftover; even count collapses to 2 leftovers.
            total += (f % 2 == 1) ? 1 : 2;
        }
        return total;
    }

    public static void main(String[] args) {
        MinimumLengthOfStringAfterOperations sol = new MinimumLengthOfStringAfterOperations();
        System.out.println(sol.minimumLength("aaabaa")); // 2
        System.out.println(sol.minimumLength("aa"));      // 2 (no operation possible)
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (26-size frequency array).
   TIPS/GOTCHAS: The leftover rule is count%2==1 -> 1, else 2 (a count of 2 cannot shrink to 0
   since the pivot itself would be consumed). Order of characters is irrelevant. */

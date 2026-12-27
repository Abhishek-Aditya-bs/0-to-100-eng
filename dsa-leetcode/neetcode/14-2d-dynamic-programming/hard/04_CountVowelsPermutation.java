/*
Problem 04: Count Vowels Permutation  [2-D Dynamic Programming | Hard]
LeetCode: 1220 - https://leetcode.com/problems/count-vowels-permutation/

--- PROBLEM STATEMENT ---
Given an integer n, count how many strings of length n can be formed under these rules
(each character is a lowercase vowel a, e, i, o, u):
  - 'a' may only be followed by 'e'
  - 'e' may only be followed by 'a' or 'i'
  - 'i' may NOT be followed by another 'i' (followed by a,e,o,u)
  - 'o' may only be followed by 'i' or 'u'
  - 'u' may only be followed by 'a'
Return the count modulo 1e9 + 7.
Constraints: 1 <= n <= 2 * 10^4.

Example:
  Input:  n = 2
  Output: 10  (ae, ea, ei, ia, ie, io, iu, oi, ou, ua)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursively build strings vowel by vowel, branching to every allowed next vowel, and count those
that reach length n. The branching factor is up to 4 per position, so this is exponential
(roughly 5 * 3^(n-1)) and impossible for n up to 20000. It recomputes the same suffix counts for
identical (position, last-vowel) states over and over.

--- OPTIMAL (how I'd explain it in an interview) ---
The state is just (length-so-far, last vowel), so I keep five counters - how many valid strings
of the current length end in each vowel. The transition is the reverse of the rules: a vowel's
new count is the sum of counts of vowels that are ALLOWED to precede it (e.g. 'a' can follow e,
i, u). I iterate n-1 times applying these transitions with modular addition, then sum the five
counters. This is O(n) time and O(1) space - effectively a linear DP / matrix recurrence.

*/

class CountVowelsPermutation {
    public int countVowelPermutation(int n) {
        final int MOD = 1_000_000_007;
        // counts of strings of current length ending in a, e, i, o, u
        long a = 1, e = 1, i = 1, o = 1, u = 1;
        for (int len = 2; len <= n; len++) {
            // each new value = sum of vowels permitted to come BEFORE it
            long na = (e + i + u) % MOD;     // a follows e, i, u
            long ne = (a + i) % MOD;         // e follows a, i
            long ni = (e + o) % MOD;         // i follows e, o
            long no = i;                     // o follows i
            long nu = (i + o) % MOD;         // u follows i, o
            a = na; e = ne; i = ni; o = no; u = nu;
        }
        return (int) ((a + e + i + o + u) % MOD);
    }

    public static void main(String[] args) {
        CountVowelsPermutation s = new CountVowelsPermutation();
        System.out.println(s.countVowelPermutation(1)); // 5
        System.out.println(s.countVowelPermutation(2)); // 10
        System.out.println(s.countVowelPermutation(5)); // 68
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Derive transitions by inverting the "followed-by" rules into "preceded-by" sums.
   Use long for the running counters and take MOD after each addition to prevent overflow. */

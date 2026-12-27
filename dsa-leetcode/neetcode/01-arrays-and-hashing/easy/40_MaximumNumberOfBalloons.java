/*
Problem 40: Maximum Number of Balloons  [Arrays & Hashing | Easy]
LeetCode: 1189 - https://leetcode.com/problems/maximum-number-of-balloons/

--- PROBLEM STATEMENT ---
Given a string text, you want to use its characters to form as many instances of the word
"balloon" as possible. Each character in text can be used at most once. Return the maximum
number of times you can spell "balloon".

Note "balloon" needs: b x1, a x1, l x2, o x2, n x1.

Constraints:
  1 <= text.length <= 10^4
  text consists of lowercase English letters.

Example:
  Input:  text = "loonbalxballpoon"
  Output: 2
  (Enough b,a,l,l,o,o,n characters to spell "balloon" twice.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to repeatedly try to "remove" the letters of "balloon" from a multiset of the
text's characters: each successful full removal adds one to the answer, and you stop when some
required letter runs out. This works but re-scans the counts every iteration, giving roughly
O(k * 7) where k is the answer plus the cost of maintaining counts. It is correct but clumsier
than necessary and easy to get wrong on the doubled letters.

--- OPTIMAL (how I'd explain it in an interview) ---
The number of words is limited by whichever required letter is the bottleneck. I count the
frequency of each letter in text, then for the doubled letters l and o I divide their counts
by 2 (since each word needs two of them). The answer is the minimum across the available counts
of b, a, l/2, o/2, n. This is one pass to count plus O(1) work, so O(n) time and O(1) space.
*/

class MaximumNumberOfBalloons {
    public int maxNumberOfBalloons(String text) {
        int[] freq = new int[26];                 // counts for 'a'..'z'
        for (char c : text.toCharArray()) {
            freq[c - 'a']++;                       // tally each character
        }
        // "balloon" uses: b1 a1 l2 o2 n1. Halve l and o because each word needs two.
        int b = freq['b' - 'a'];
        int a = freq['a' - 'a'];
        int l = freq['l' - 'a'] / 2;               // integer division -> pairs of l available
        int o = freq['o' - 'a'] / 2;               // pairs of o available
        int n = freq['n' - 'a'];
        // The scarcest letter caps how many full words we can build.
        return Math.min(Math.min(b, a), Math.min(Math.min(l, o), n));
    }

    public static void main(String[] args) {
        MaximumNumberOfBalloons s = new MaximumNumberOfBalloons();
        System.out.println(s.maxNumberOfBalloons("loonbalxballpoon")); // expected 2
        System.out.println(s.maxNumberOfBalloons("leetcode"));         // expected 0
        System.out.println(s.maxNumberOfBalloons("nlaebolko"));        // expected 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Don't forget l and o appear twice in the
   word -- integer-divide their counts by 2 before taking the minimum. */

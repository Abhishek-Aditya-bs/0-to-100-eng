/*
Problem 06: Find K-Length Substrings With No Repeated Characters  [Sliding Window | Medium]
LeetCode: 1100 - https://leetcode.com/problems/find-k-length-substrings-with-no-repeated-characters/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a string s and an integer k, return the number of substrings in s of length k with no
repeated characters.

Constraints:
  1 <= s.length <= 10^4
  All characters of s are lowercase English letters.
  1 <= k <= 10^4

Worked example:
  Input: s = "havefunonleetcode", k = 5
  Output: 6
  Explanation: The 6 valid substrings are 'havef','avefu','vefun','efuno','etcod','tcode'.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Slide a window of length k across s; for each of the O(n) starting positions, check whether the
k characters are all unique by inserting them into a set and seeing if the set reaches size k.
Each check is O(k), so total time is O(n*k). It works but redundantly re-examines overlapping
characters between consecutive windows.

--- OPTIMAL (how I'd explain it in an interview) ---
Since there are only 26 lowercase letters, any window longer than 26 must contain a repeat, so
if k > 26 (or k > n) the answer is immediately 0. Otherwise maintain a fixed-size window of
length k with a 26-element frequency array and a running count of distinct (non-zero) characters.
Slide one step at a time: add the incoming char and remove the outgoing one, updating the
distinct counter. Whenever the window has size k and exactly k distinct characters, increment the
answer. O(n) time, O(1) space.
*/

class FindKLengthSubstringsWithNoRepeatedCharacters {

    public int numKLenSubstrNoRepeats(String s, int k) {
        int n = s.length();
        // More than 26 distinct lowercase letters is impossible -> no valid window.
        if (k > n || k > 26) return 0;

        int[] freq = new int[26]; // frequency of each letter inside the window
        int distinct = 0;         // number of letters with freq > 0
        int answer = 0;

        for (int right = 0; right < n; right++) {
            int in = s.charAt(right) - 'a';
            if (freq[in]++ == 0) distinct++; // a new distinct letter entered

            // Once the window exceeds size k, drop the leftmost char.
            if (right >= k) {
                int out = s.charAt(right - k) - 'a';
                if (--freq[out] == 0) distinct--; // letter fully left the window
            }

            // A length-k window with k distinct chars has no repeats.
            if (right >= k - 1 && distinct == k) answer++;
        }

        return answer;
    }

    public static void main(String[] args) {
        FindKLengthSubstringsWithNoRepeatedCharacters sol =
                new FindKLengthSubstringsWithNoRepeatedCharacters();
        System.out.println(sol.numKLenSubstrNoRepeats("havefunonleetcode", 5)); // 6
        System.out.println(sol.numKLenSubstrNoRepeats("home", 5));              // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (26-slot array).
   TIPS/GOTCHAS: Early-return when k > 26; "no repeats" <=> distinct count == window size k. */

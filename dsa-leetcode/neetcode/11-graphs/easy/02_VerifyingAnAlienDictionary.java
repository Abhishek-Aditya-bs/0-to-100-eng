/*
Problem 02: Verifying An Alien Dictionary  [Graphs | Easy]
LeetCode: 953 - https://leetcode.com/problems/verifying-an-alien-dictionary/

--- PROBLEM STATEMENT ---
In an alien language that also uses lowercase English letters, the order of the alphabet is some
permutation given by the string `order`. Given a sequence of `words` written in this alien language,
return true if and only if the words are sorted lexicographically according to the alien order.

Constraints:
- 1 <= words.length <= 100, 1 <= words[i].length <= 20
- order.length == 26; all characters in words[i] and order are lowercase English letters.
- order is a permutation of all 26 lowercase letters.

Example:
Input: words = ["word","world","row"], order = "worldabcefghijkmnpqstuvxyz"
Output: false
Explanation: 'd' comes after 'l' in this alien order, so "word" > "world", which is out of order.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward approach is to fully sort a copy of the words array using a custom comparator that
maps each character to its rank in `order`, then check whether the sorted result equals the original
array. That confirms the ordering but costs O(N log N * L) time for the sort plus the comparator work,
which is more than necessary because we never actually need a total sort, only to validate adjacency.

--- OPTIMAL (how I'd explain it in an interview) ---
A list is sorted iff every adjacent pair is in order, so I only need to check consecutive pairs. First
I build a rank array mapping each letter to its position in `order` for O(1) comparison. For each pair
(w1, w2) I compare character by character at the first differing position: if w1's char ranks higher
than w2's, it's out of order -> return false; if w2's char ranks higher, this pair is fine, move on. If
no differing char is found, the shorter word must come first, so if w1 is longer than w2 it's invalid.
This is a single linear scan, O(total characters) time and O(1) extra space.
*/

class VerifyingAnAlienDictionary {

    public boolean isAlienSorted(String[] words, String order) {
        // rank[c] = position of character c in the alien order, for O(1) comparison
        int[] rank = new int[26];
        for (int i = 0; i < order.length(); i++) {
            rank[order.charAt(i) - 'a'] = i;
        }

        // a list is sorted iff every adjacent pair is sorted
        for (int i = 0; i < words.length - 1; i++) {
            if (!inOrder(words[i], words[i + 1], rank)) {
                return false;
            }
        }
        return true;
    }

    private boolean inOrder(String w1, String w2, int[] rank) {
        int n = Math.min(w1.length(), w2.length());
        for (int j = 0; j < n; j++) {
            char a = w1.charAt(j);
            char b = w2.charAt(j);
            if (a != b) {
                // first differing char decides the ordering of this pair
                return rank[a - 'a'] < rank[b - 'a'];
            }
        }
        // all compared chars equal: shorter (or equal length) word must come first
        return w1.length() <= w2.length();
    }

    public static void main(String[] args) {
        VerifyingAnAlienDictionary sol = new VerifyingAnAlienDictionary();

        System.out.println("Example 1: " + sol.isAlienSorted(
                new String[]{"hello", "leetcode"}, "hlabcdefgijkmnopqrstuvwxyz")); // true

        System.out.println("Example 2: " + sol.isAlienSorted(
                new String[]{"word", "world", "row"}, "worldabcefghijkmnpqstuvxyz")); // false
    }
}

/* COMPLEXITY: Time O(total number of characters across all words), Space O(1) (fixed 26-size array).
   TIPS/GOTCHAS: Don't forget the prefix case — "apple" must come before "app" is INVALID; the longer
   word cannot precede its own prefix. Only need to compare adjacent pairs, not fully sort. */

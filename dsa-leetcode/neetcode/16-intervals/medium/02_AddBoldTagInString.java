/*
Problem 02: Add Bold Tag in String  [Intervals | Medium]
LeetCode: 616 - https://leetcode.com/problems/add-bold-tag-in-string/
LOCKED (LeetCode Premium): statement reconstructed from public sources.
(Identical twin of LC 758 "Bold Words in String".)

--- PROBLEM STATEMENT ---
Given a string `s` and a list of strings `words`, add closed pairs of bold tags
<b> and </b> to wrap the substrings of `s` that exist in `words`. If two such
substrings overlap, wrap them together in a single pair of bold tags. Also, if
two wrapped substrings are consecutive (touching), combine them into one pair.
Return s after adding the bold tags.

Constraints:
- 1 <= s.length <= 1000
- 0 <= words.length <= 100, 1 <= words[i].length <= 1000
- s and words[i] consist of lowercase/uppercase English letters and digits.

Example:
  Input:  s = "abcxyz123", words = ["abc","123"]
  Output: "<b>abc</b>xyz<b>123</b>"

  Input:  s = "aaabbb", words = ["aa","b"]
  Output: "<b>aaabbb</b>"  (intervals [0,1],[1,2],[3],[4],[5] merge into [0,5])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every word, scan s for all occurrences using indexOf in a loop, recording
each matched [start,end] interval. Then merge those intervals and emit tags.
Finding matches costs O(W * N * L) where W=#words, N=|s|, L=avg word length;
collecting can produce up to O(N) intervals. Sorting/merging them is O(N log N).
It works but the bookkeeping of merging overlapping/adjacent intervals is the
tricky part.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a boolean array `bold` of length |s| marking every character that is part of
ANY matched word. For each word, find all start positions in s and mark
[start, start+len) true. This collapses the entire "merge overlapping/adjacent
intervals" problem into a single pass over the boolean mask: whenever bold[i]
flips false->true open a <b>, true->false close </b>. Adjacency and overlap are
handled implicitly because contiguous true runs are one bold region.
*/

import java.util.Arrays;

class AddBoldTagInString {

    public String addBoldTag(String s, String[] words) {
        int n = s.length();
        boolean[] bold = new boolean[n];

        // Mark every index covered by any word occurrence.
        for (String w : words) {
            int start = s.indexOf(w);
            while (start != -1) {
                int end = start + w.length();
                for (int i = start; i < end; i++) bold[i] = true;
                start = s.indexOf(w, start + 1); // find next overlapping occurrence
            }
        }

        // Single pass: open/close tags on the boundaries of true-runs.
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (bold[i] && (i == 0 || !bold[i - 1])) sb.append("<b>");
            sb.append(s.charAt(i));
            if (bold[i] && (i == n - 1 || !bold[i + 1])) sb.append("</b>");
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        AddBoldTagInString s = new AddBoldTagInString();
        System.out.println(s.addBoldTag("abcxyz123", new String[]{"abc", "123"}));
        // <b>abc</b>xyz<b>123</b>
        System.out.println(s.addBoldTag("aaabbb", new String[]{"aa", "b"}));
        // <b>aaabbb</b>
        System.out.println(Arrays.toString(new String[]{})); // no-op demo
    }
}

/* COMPLEXITY: Time O(W * N * L) for marking + O(N) emit; Space O(N).
   TIPS/GOTCHAS: Use indexOf(w, start+1) so overlapping occurrences are all
   marked. The boolean mask elegantly auto-merges overlapping AND adjacent hits. */

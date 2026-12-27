/*
Problem 26: Partition Labels  [Greedy | Medium]
LeetCode: 763 - https://leetcode.com/problems/partition-labels/

--- PROBLEM STATEMENT ---
You are given a string s. Partition s into as many parts as possible so that each letter appears
in at most one part (no letter is split across two parts). Return a list of integers representing
the sizes of these parts, in order.

Constraints: 1 <= s.length <= 500; s consists of lowercase English letters.

Example:
  Input:  s = "ababcbacadefegdehijhklij"
  Output: [9,7,8]   (parts: "ababcbaca", "defegde", "hijhklij")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach would, for each candidate cut position, verify that no letter before the cut
also appears after it - re-scanning the rest of the string each time. Checking every possible set
of cut points and validating the constraint per partition is roughly O(n^2) or worse, since each
validation re-walks much of the string. Workable for n <= 500 but unnecessarily slow.

--- OPTIMAL (how I'd explain it in an interview) ---
For each letter, precompute the last index where it appears. Then sweep left to right tracking the
farthest "must-reach" boundary = the max of last-occurrence indices of all letters seen so far in
the current part. When the current index equals that boundary, every letter in the current part is
fully contained, so we close the partition here, record its length, and start a fresh part. This
greedy single pass over the string is O(n) after an O(n) precompute.
*/

import java.util.ArrayList;
import java.util.List;

class PartitionLabels {
    public List<Integer> partitionLabels(String s) {
        int[] last = new int[26];                    // last index each letter appears
        for (int i = 0; i < s.length(); i++) {
            last[s.charAt(i) - 'a'] = i;
        }
        List<Integer> result = new ArrayList<>();
        int start = 0, end = 0;                       // [start, end] = current partition bounds
        for (int i = 0; i < s.length(); i++) {
            end = Math.max(end, last[s.charAt(i) - 'a']); // extend to cover this letter fully
            if (i == end) {                           // every letter so far ends by here -> cut
                result.add(end - start + 1);
                start = i + 1;                        // begin next partition
            }
        }
        return result;
    }

    public static void main(String[] args) {
        PartitionLabels s = new PartitionLabels();
        System.out.println(s.partitionLabels("ababcbacadefegdehijhklij")); // [9, 7, 8]
        System.out.println(s.partitionLabels("eccbbbbdec"));               // [10]
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (fixed 26-entry table; output not counted).
   TIPS/GOTCHAS: The key trick is precomputing each letter's last occurrence, then cutting only
   when i reaches the running max boundary. */

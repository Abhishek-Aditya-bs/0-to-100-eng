/*
Problem 22: Top K Frequent Elements  [Arrays & Hashing | Medium]
LeetCode: 347 - https://leetcode.com/problems/top-k-frequent-elements/

--- PROBLEM STATEMENT ---
Given an integer array `nums` and an integer `k`, return the `k` most frequent
elements. You may return the answer in any order. It is guaranteed that the
answer is unique.

Constraints:
- 1 <= nums.length <= 10^5
- -10^4 <= nums[i] <= 10^4
- k is in the range [1, number of unique elements in nums]
- The answer is guaranteed to be unique
- Follow-up: algorithm should run better than O(n log n)

Example:
  Input:  nums = [1,1,1,2,2,3], k = 2
  Output: [1,2]   (1 appears 3x, 2 appears 2x -> the two most frequent)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Build a frequency map, then sort the unique elements by frequency descending and
take the first k. Sorting costs O(u log u) where u is the number of unique
values, so overall O(n + u log u) which is dominated by the sort. Simple to
write but does more work than required since we only need the top k, not a full
ordering of everything.

--- OPTIMAL (how I'd explain it in an interview) ---
Count frequencies in a hash map. The key insight is that frequencies are bounded
by n (an element can appear at most n times), so we can use bucket sort: create
an array of buckets indexed by frequency, where bucket[f] holds all values that
occur exactly f times. Walk the buckets from highest frequency down, collecting
values until we have k. This avoids any comparison sort and runs in O(n) time
and space. A heap of size k is an alternative giving O(n log k).
*/

import java.util.*;

class TopKFrequentElements {
    public int[] topKFrequent(int[] nums, int k) {
        // Step 1: frequency map.
        Map<Integer, Integer> freq = new HashMap<>();
        for (int x : nums) freq.merge(x, 1, Integer::sum);

        // Step 2: bucket[f] = list of numbers occurring exactly f times. Max freq is nums.length.
        List<Integer>[] buckets = new List[nums.length + 1];
        for (Map.Entry<Integer, Integer> e : freq.entrySet()) {
            int f = e.getValue();
            if (buckets[f] == null) buckets[f] = new ArrayList<>();
            buckets[f].add(e.getKey());
        }

        // Step 3: gather from highest frequency downward until we have k elements.
        int[] res = new int[k];
        int idx = 0;
        for (int f = buckets.length - 1; f >= 0 && idx < k; f--) {
            if (buckets[f] == null) continue;
            for (int val : buckets[f]) {
                res[idx++] = val;
                if (idx == k) break;
            }
        }
        return res;
    }

    public static void main(String[] args) {
        TopKFrequentElements sol = new TopKFrequentElements();
        System.out.println(Arrays.toString(sol.topKFrequent(new int[]{1,1,1,2,2,3}, 2))); // [1, 2]
        System.out.println(Arrays.toString(sol.topKFrequent(new int[]{1}, 1)));           // [1]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the map and buckets.
   TIPS/GOTCHAS: Bucket sort beats the sort-by-frequency approach. Generic array of List needs unchecked cast. */

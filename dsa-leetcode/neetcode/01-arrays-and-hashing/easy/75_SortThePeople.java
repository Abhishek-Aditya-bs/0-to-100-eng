/*
Problem 75: Sort the People  [Arrays & Hashing | Easy]
LeetCode: 2418 - https://leetcode.com/problems/sort-the-people/

--- PROBLEM STATEMENT ---
You are given an array names and a parallel array heights of distinct positive
integers, where names[i] and heights[i] denote the name and height of the i-th
person. Sort the people in DESCENDING order of height and return the names in that
order.

Constraints:
- n == names.length == heights.length
- 1 <= n <= 1000
- 1 <= names[i].length <= 20, names[i] consists of lowercase/uppercase letters.
- 1 <= heights[i] <= 10^5, all heights are distinct.

Example:
Input:  names = ["Mary","John","Emma"], heights = [180,165,170]
Output: ["Mary","Emma","John"]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward idea is to keep the two arrays in sync while sorting by height.
For example, do a selection/bubble sort on heights and apply every swap to the
names array too, so the parallel relationship is preserved. That is simple but the
nested-loop sort is O(n^2) time, O(1) space. It works for n up to 1000 but doesn't
scale and is easy to get wrong with the parallel swaps.

--- OPTIMAL (how I'd explain it in an interview) ---
Pair each index with its height and sort the indices by height descending, then
read names in that index order. A clean way: build an Integer[] of indices and sort
it with a comparator on heights[b]-heights[a]. Because heights are distinct there
are no ties to break. This is O(n log n) time and O(n) space for the index array,
and it cleanly avoids manually shuffling two arrays in lockstep.
*/

import java.util.Arrays;

class SortThePeople {

    static String[] sortPeople(String[] names, int[] heights) {
        Integer[] idx = new Integer[names.length];   // index permutation we will sort
        for (int i = 0; i < idx.length; i++) idx[i] = i;

        // sort indices by their height in DESCENDING order
        Arrays.sort(idx, (a, b) -> heights[b] - heights[a]);

        String[] result = new String[names.length];
        for (int i = 0; i < idx.length; i++) {
            result[i] = names[idx[i]];               // pull the name at the sorted index
        }
        return result;
    }

    public static void main(String[] args) {
        String[] names = {"Mary", "John", "Emma"};
        int[] heights = {180, 165, 170};
        System.out.println(Arrays.toString(sortPeople(names, heights)));
        // [Mary, Emma, John]
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).  TIPS/GOTCHAS: Sort indices (not the
   names) to keep both arrays aligned. heights[b]-heights[a] is safe from overflow
   here since heights <= 1e5; use Integer.compare for very large value ranges. */

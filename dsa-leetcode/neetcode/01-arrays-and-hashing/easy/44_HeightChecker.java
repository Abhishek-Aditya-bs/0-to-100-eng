/*
Problem 44: Height Checker  [Arrays & Hashing | Easy]
LeetCode: 1051 - https://leetcode.com/problems/height-checker/

--- PROBLEM STATEMENT ---
A school is trying to take an annual photo of all the students. They should stand in
non-decreasing order by height. Let expected be the array obtained by sorting heights in
non-decreasing order. Return the number of indices i where heights[i] != expected[i].

Constraints:
  1 <= heights.length <= 100
  1 <= heights[i] <= 100

Example:
  Input:  heights = [1,1,4,2,1,3]
  Output: 3
  (Sorted expected = [1,1,1,2,3,4]; indices 2, 4, 5 differ.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The direct approach is to copy the array, sort the copy with a comparison sort to get the
expected ordering, then compare element by element counting mismatched positions. Sorting costs
O(n log n) time and O(n) space for the copy. That is perfectly acceptable here given n <= 100,
but it does more work than the tiny value range strictly requires.

--- OPTIMAL (how I'd explain it in an interview) ---
Because heights are bounded by 100, I can counting-sort instead of comparison-sorting. I tally
each height into a count array of size 101, then walk heights from 1 to 100 reproducing the
sorted order; while walking I compare each emitted value against the original array position and
count differences. This is O(n + k) time where k is the value range, and O(k) extra space, beating
the O(n log n) comparison sort.
*/

class HeightChecker {
    public int heightChecker(int[] heights) {
        int[] count = new int[101]; // heights are in [1,100]
        // Tally how many students have each height.
        for (int h : heights) {
            count[h]++;
        }
        int mismatches = 0;
        int idx = 0; // position in the original heights array we're comparing against
        // Emit heights in sorted order by walking the value range low to high.
        for (int h = 1; h <= 100; h++) {
            while (count[h]-- > 0) {              // emit this height count[h] times
                if (heights[idx] != h) mismatches++; // compare expected vs original
                idx++;
            }
        }
        return mismatches;
    }

    public static void main(String[] args) {
        HeightChecker s = new HeightChecker();
        System.out.println(s.heightChecker(new int[]{1, 1, 4, 2, 1, 3})); // 3
        System.out.println(s.heightChecker(new int[]{5, 1, 2, 3, 4}));    // 5
        System.out.println(s.heightChecker(new int[]{1, 2, 3, 4, 5}));    // 0
    }
}

/* COMPLEXITY: Time O(n + k), Space O(k) with k = 100.  TIPS/GOTCHAS: A plain sort + compare is
   fully accepted too; counting sort just exploits the bounded value range. */

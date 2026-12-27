/*
Problem 68: Sort the Jumbled Numbers  [Arrays & Hashing | Medium]
LeetCode: 2191 - https://leetcode.com/problems/sort-the-jumbled-numbers/

--- PROBLEM STATEMENT ---
You are given a 0-indexed integer array mapping which represents the mapping rule of a shuffled
decimal system: mapping[i] = j means digit i should be mapped to digit j. The MAPPED VALUE of an
integer is obtained by replacing each digit with its mapped digit (keeping order). You are given
an array nums. Return the array nums sorted in NON-DECREASING order by mapped value. Numbers with
the same mapped value keep their original RELATIVE order (stable sort).
Constraints: mapping.length == 10; 0 <= mapping[i] <= 9, values distinct; 1 <= nums.length <= 3*10^4;
0 <= nums[i] < 10^9.

Worked example:
    Input:  mapping = [8,9,4,0,2,1,3,5,7,6], nums = [991,338,38]
    Output: [338,38,991]
    (991->669, 338->007=7, 38->07=7; mapped values 7,7,669 -> stable keeps 338 before 38)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For comparison-based sorting, every comparison could recompute the mapped value of each operand by
converting it to a string and remapping its digits. That recomputes the mapped value O(n log n)
times, repeating the per-number digit work over and over. It is correct but wastefully recomputes
the expensive key inside the comparator.

--- OPTIMAL (how I'd explain it in an interview) ---
Compute each number's mapped value EXACTLY ONCE up front (transform-then-sort / Schwartzian
transform). For each num, walk its digits, remap each via mapping[], rebuild the integer, and pair
it with its original index. Then stably sort the pairs by mapped value; sorting on index as a tie-
breaker preserves original relative order. Finally read out the originals in sorted order.
*/

import java.util.Arrays;

class SortTheJumbledNumbers {

    public int[] sortJumbled(int[] mapping, int[] nums) {
        int n = nums.length;
        // each entry: {mappedValue, originalIndex}
        long[][] keyed = new long[n][2];

        for (int i = 0; i < n; i++) {
            keyed[i][0] = mappedValue(mapping, nums[i]); // compute key once
            keyed[i][1] = i;                             // remember original position
        }

        // sort by mapped value asc; tie -> smaller original index first (keeps it stable)
        Arrays.sort(keyed, (a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0])
                                                  : Long.compare(a[1], b[1]));

        int[] result = new int[n];
        for (int i = 0; i < n; i++) result[i] = nums[(int) keyed[i][1]];
        return result;
    }

    // remap each digit of num using mapping[], preserving digit order
    private long mappedValue(int[] mapping, int num) {
        if (num == 0) return mapping[0]; // special case: the single digit 0
        String s = Integer.toString(num);
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            sb.append(mapping[c - '0']); // replace digit with its mapped digit
        }
        return Long.parseLong(sb.toString()); // mapped value may have leading zeros -> use numeric value
    }

    public static void main(String[] args) {
        SortTheJumbledNumbers s = new SortTheJumbledNumbers();
        System.out.println(Arrays.toString(
                s.sortJumbled(new int[]{8, 9, 4, 0, 2, 1, 3, 5, 7, 6}, new int[]{991, 338, 38}))); // [338, 38, 991]
        System.out.println(Arrays.toString(
                s.sortJumbled(new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9}, new int[]{789, 456, 123}))); // [123, 456, 789]
    }
}

/* COMPLEXITY: Time O(n log n + n*d) where d=digits per number; Space O(n).
   TIPS/GOTCHAS: Compute each mapped value ONCE, not inside the comparator. Leading zeros in the
   mapped value are fine since we compare numeric values. Tie-break on original index for stability. */

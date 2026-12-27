/*
Problem 05: Largest Combination With Bitwise AND Greater Than Zero  [Bit Manipulation | Medium]
LeetCode: 2275 - https://leetcode.com/problems/largest-combination-with-bitwise-and-greater-than-zero/

--- PROBLEM STATEMENT ---
The bitwise AND of an array nums is the bitwise AND of all integers in it
(e.g. for nums = [1,5,3], AND = 1 & 5 & 3 = 1; for nums = [7], AND = 7).
You are given an array of positive integers candidates. Each number may be used at most
once in a combination. Return the SIZE of the largest combination of candidates whose
bitwise AND is greater than 0.

Constraints:
  1 <= candidates.length <= 10^5
  1 <= candidates[i] <= 10^7   (fits in ~24 bits)

Example:
  Input:  candidates = [16,17,71,62,12,24,14]
  Output: 4
  ([16,17,62,24] -> 16 & 17 & 62 & 24 = 16 > 0)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The literal reading is to try every subset of candidates, compute its AND, and track the
largest subset whose AND stays positive. There are 2^n subsets, so this is exponential and
utterly infeasible for n up to 1e5. Even pruning by stopping when the running AND hits 0
does not save the worst case. We need to reframe what "AND > 0" actually requires.

--- OPTIMAL (how I'd explain it in an interview) ---
A combination's AND is > 0 iff there is some bit position where ALL chosen numbers have a 1.
So the best combination for a given bit is simply every candidate that has that bit set, and
its AND is guaranteed >= that bit value > 0. The answer is therefore the maximum, over all
bit positions (0..~24 since values <= 1e7 < 2^24), of the count of candidates with that bit set.
Tally a per-bit counter in one pass and take the max. O(n * B) time, O(B) space.
*/

class LargestCombinationWithBitwiseANDGreaterThanZero {
    public int largestCombination(int[] candidates) {
        // candidates[i] <= 1e7 < 2^24, so 24 bits is enough; use 32 to be safe.
        int[] bitCount = new int[32];
        for (int c : candidates) {
            for (int b = 0; b < 32; b++) {
                if ((c & (1 << b)) != 0) bitCount[b]++; // this number shares bit b
            }
        }
        int best = 0;
        // Largest group sharing a common set bit -> their AND has that bit set, so > 0.
        for (int cnt : bitCount) best = Math.max(best, cnt);
        return best;
    }

    public static void main(String[] args) {
        LargestCombinationWithBitwiseANDGreaterThanZero s =
            new LargestCombinationWithBitwiseANDGreaterThanZero();
        System.out.println(s.largestCombination(new int[]{16,17,71,62,12,24,14})); // 4
        System.out.println(s.largestCombination(new int[]{8,8}));                   // 2
    }
}

/* COMPLEXITY: Time O(n * B) with B = bit width (~32), Space O(B).
   TIPS/GOTCHAS: Key reframing - AND>0 only needs ONE shared set bit, not a full nonzero AND
   across all bits. Answer = max count of numbers sharing any single bit position. */

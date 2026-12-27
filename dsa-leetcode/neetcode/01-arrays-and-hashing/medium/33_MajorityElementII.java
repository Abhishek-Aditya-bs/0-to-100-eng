/*
Problem 33: Majority Element II  [Arrays & Hashing | Medium]
LeetCode: 229 - https://leetcode.com/problems/majority-element-ii/

--- PROBLEM STATEMENT ---
Given an integer array nums of size n, return all elements that appear more than floor(n/3)
times. The answer can be returned in any order.

Constraints:
- 1 <= nums.length <= 5*10^4
- -10^9 <= nums[i] <= 10^9
- Follow-up: solve in O(n) time and O(1) space.

Example:
Input:  nums = [3,2,3]
Output: [3]
(3 appears 2 times which is more than floor(3/3)=1.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest approach uses a HashMap to count every element's frequency in one pass, then
collects all keys whose count exceeds floor(n/3). This is O(n) time but uses O(n) extra
space for the map. An even more naive version counts occurrences of each distinct value
with nested loops, giving O(n^2). Both are correct; the hashmap version is the natural
first answer in an interview but doesn't meet the O(1) space follow-up.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: there can be AT MOST two elements appearing more than n/3 times. I use the
Boyer-Moore voting algorithm generalized to two candidates. Maintain two candidates with
counts; for each number, if it matches a candidate increment that count, else if a count
is zero adopt it as a new candidate, otherwise decrement both counts. After this pass the
two survivors are the only possible answers, so I do a second pass to verify each actually
exceeds n/3. This runs in O(n) time and O(1) space.
*/

import java.util.*;

class MajorityElementII {
    public List<Integer> majorityElement(int[] nums) {
        // two candidate slots (at most two values can exceed n/3)
        Integer cand1 = null, cand2 = null;
        int count1 = 0, count2 = 0;

        // PASS 1: Boyer-Moore voting for two candidates
        for (int num : nums) {
            if (cand1 != null && num == cand1) {
                count1++;                       // reinforce candidate 1
            } else if (cand2 != null && num == cand2) {
                count2++;                       // reinforce candidate 2
            } else if (count1 == 0) {
                cand1 = num; count1 = 1;         // empty slot 1 -> adopt
            } else if (count2 == 0) {
                cand2 = num; count2 = 1;         // empty slot 2 -> adopt
            } else {
                count1--; count2--;              // a vote against both candidates
            }
        }

        // PASS 2: verify the two survivors actually exceed n/3
        count1 = 0; count2 = 0;
        for (int num : nums) {
            if (cand1 != null && num == cand1) count1++;
            else if (cand2 != null && num == cand2) count2++;
        }

        List<Integer> result = new ArrayList<>();
        int threshold = nums.length / 3;
        if (count1 > threshold) result.add(cand1);
        if (count2 > threshold) result.add(cand2);
        return result;
    }

    public static void main(String[] args) {
        MajorityElementII sol = new MajorityElementII();
        System.out.println(sol.majorityElement(new int[]{3, 2, 3}));       // expected [3]
        System.out.println(sol.majorityElement(new int[]{1}));             // expected [1]
        System.out.println(sol.majorityElement(new int[]{1, 2, 2, 3, 2})); // expected [2]
    }
}

/* COMPLEXITY: Time O(n) (two passes), Space O(1).
   TIPS/GOTCHAS: At most TWO answers possible. The verification pass is mandatory — the
   voting phase only narrows candidates, it does not guarantee they exceed n/3. */

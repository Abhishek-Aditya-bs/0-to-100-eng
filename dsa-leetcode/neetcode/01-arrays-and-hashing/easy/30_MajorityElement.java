/*
Problem 30: Majority Element  [Arrays & Hashing | Easy]
LeetCode: 169 - https://leetcode.com/problems/majority-element/

--- PROBLEM STATEMENT ---
Given an array nums of size n, return the majority element. The majority element is
the element that appears more than floor(n / 2) times. You may assume that the
majority element always exists in the array.

Constraints:
- n == nums.length
- 1 <= n <= 5 * 10^4
- -10^9 <= nums[i] <= 10^9

Example:
  Input:  nums = [2,2,1,1,1,2,2]
  Output: 2
  Input:  nums = [3,2,3]
  Output: 3

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest idea is a hash map counting occurrences of each value, then returning
the one whose count exceeds n/2. That is O(n) time but O(n) space. Even simpler but
slower is, for each candidate, counting how many times it appears via a nested scan,
which is O(n^2). Both work given the guarantee, but we can do better on space than
the hash map.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is the Boyer-Moore Voting Algorithm. Because the majority element
appears more than half the time, if we pair off and cancel different elements, the
majority survives. I keep a candidate and a count: when count hits 0 I adopt the
current element as candidate; I increment count when the element matches the
candidate and decrement otherwise. The surviving candidate is the answer in one
O(n) pass with O(1) space.
*/

class MajorityElement {
    public int majorityElement(int[] nums) {
        int candidate = nums[0]; // current guess for the majority element
        int count = 0;           // net votes for the candidate

        for (int num : nums) {
            if (count == 0) {
                candidate = num; // no leader; adopt current element as new candidate
            }
            // Same value reinforces the candidate; different value cancels one vote.
            count += (num == candidate) ? 1 : -1;
        }
        // Guaranteed majority exists, so the survivor is the answer.
        return candidate;
    }

    public static void main(String[] args) {
        MajorityElement sol = new MajorityElement();
        System.out.println(sol.majorityElement(new int[]{2,2,1,1,1,2,2})); // 2
        System.out.println(sol.majorityElement(new int[]{3,2,3}));         // 3
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Boyer-Moore is only guaranteed correct because a strict majority exists; if it
   might not, you'd need a final verification pass to confirm the candidate's count > n/2. */

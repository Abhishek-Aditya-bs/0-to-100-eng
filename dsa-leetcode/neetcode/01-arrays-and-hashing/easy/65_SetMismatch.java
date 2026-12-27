/*
Problem 65: Set Mismatch  [Arrays & Hashing | Easy]
LeetCode: 645 - https://leetcode.com/problems/set-mismatch/

--- PROBLEM STATEMENT ---
You have a set of integers s that originally contained all numbers from 1 to n.
Due to an error, ONE number got duplicated to the value of ANOTHER number, so the
set now wrongly contains one number twice and is missing one number. You are given
the corrupted array nums. Return an int[] of size 2: [duplicatedNumber, missingNumber].

Constraints:
  - 2 <= nums.length == n <= 10^4
  - 1 <= nums[i] <= n

Example:
  Input:  nums = [1,2,2,4]
  Output: [2,3]
  Explanation: 2 appears twice (the duplicate) and 3 is missing.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Count how often each value 1..n occurs using a frequency array. The value with count
2 is the duplicate, and the value with count 0 is the missing one. Scan the counts to
extract both. This is O(n) time but uses O(n) extra space for the count array; an even
more naive variant would, for each value 1..n, scan the whole array to count it, which
is O(n^2) time.

--- OPTIMAL (how I'd explain it in an interview) ---
We can find the answer in O(1) extra space using in-place "index marking" since values
are in 1..n. Walk the array; for each value v take its home slot index |v|-1 and look
at the sign there. If it's already negative we've seen v before, so v is the duplicate;
otherwise flip that slot's sign to mark v as seen. After marking, the one slot still
positive corresponds to the missing number (index+1). Restore signs if the input must
stay intact. This is a single linear pass in O(n) time, O(1) auxiliary space.
*/

import java.util.Arrays;

class SetMismatch {

    public int[] findErrorNums(int[] nums) {
        int duplicate = -1;
        // Index-marking: use the sign at slot (value-1) to record "value was seen".
        for (int x : nums) {
            int idx = Math.abs(x) - 1; // Home slot for this value (values are 1..n).
            if (nums[idx] < 0) {
                // Slot already flipped -> this value was encountered before -> duplicate.
                duplicate = idx + 1;
            } else {
                // First sighting: flip the slot's sign to mark the value as seen.
                nums[idx] = -nums[idx];
            }
        }

        int missing = -1;
        // The only still-positive slot was never marked, so its value is absent.
        for (int i = 0; i < nums.length; i++) {
            if (nums[i] > 0) {
                missing = i + 1;
                break;
            }
        }

        // Restore the array so we don't leave it mutated (good interview hygiene).
        for (int i = 0; i < nums.length; i++) nums[i] = Math.abs(nums[i]);

        return new int[]{duplicate, missing};
    }

    public static void main(String[] args) {
        SetMismatch sol = new SetMismatch();
        System.out.println(Arrays.toString(sol.findErrorNums(new int[]{1, 2, 2, 4}))); // [2, 3]
        System.out.println(Arrays.toString(sol.findErrorNums(new int[]{3, 2, 3, 4, 6, 5}))); // [3, 1]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Always use Math.abs(x) when reading a value
   since earlier marking may have negated it; the O(1)-space sign trick relies on values being 1..n. */

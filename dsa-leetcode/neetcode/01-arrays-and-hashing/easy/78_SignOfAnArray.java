/*
Problem 78: Sign of an Array  [Arrays & Hashing | Easy]
LeetCode: 1822 - https://leetcode.com/problems/sign-of-the-product-of-an-array/

--- PROBLEM STATEMENT ---
There is a function signFunc(x) that returns 1 if x is positive, -1 if x is
negative, and 0 if x is 0. Given an integer array nums, let product be the product
of all values in nums. Return signFunc(product).

Constraints:
- 1 <= nums.length <= 1000
- -100 <= nums[i] <= 100

Example:
Input:  nums = [-1,-2,-3,-4,3,2,1]
Output: 1   (product = 144 which is positive, so sign is 1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The literal approach is to multiply all the numbers together into a running product
and then return its sign. This is O(n) time, O(1) space, but it is dangerous: with
up to 1000 values each as large as 100, the product overflows 32-bit and even
64-bit integers quickly, producing wrong results. We only care about the SIGN, not
the magnitude, so computing the full product is wasteful and bug-prone.

--- OPTIMAL (how I'd explain it in an interview) ---
The only thing that matters is whether any element is zero and how many negatives
there are. If any element is 0, the product is 0, so return 0 immediately. Otherwise
count negatives: an even count yields a positive product (return 1), an odd count
yields a negative product (return -1). A single O(n) pass tracking a sign toggle
avoids all overflow risk and never computes the actual product.
*/

class SignOfAnArray {

    static int arraySign(int[] nums) {
        int sign = 1;                         // running sign, flips on each negative
        for (int v : nums) {
            if (v == 0) return 0;             // any zero makes the whole product zero
            if (v < 0) sign = -sign;          // each negative flips the sign
        }
        return sign;                          // even negatives -> 1, odd -> -1
    }

    public static void main(String[] args) {
        System.out.println(arraySign(new int[]{-1,-2,-3,-4,3,2,1})); // 1
        System.out.println(arraySign(new int[]{1,5,0,2,-3}));        // 0
        System.out.println(arraySign(new int[]{-1,1,-1,1,-1}));      // -1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Never multiply the values --
   the product overflows. Track sign by toggling on negatives and short-circuit on
   the first zero. */

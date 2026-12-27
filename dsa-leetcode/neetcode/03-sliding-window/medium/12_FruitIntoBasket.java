/*
Problem 12: Fruit into Basket  [Sliding Window | Medium]
LeetCode: 904 - https://leetcode.com/problems/fruit-into-baskets/

--- PROBLEM STATEMENT ---
You are visiting a farm with a single row of fruit trees, given as an array fruits
where fruits[i] is the type of fruit the i-th tree produces. You have two baskets and
each basket can hold only a single type of fruit (unlimited quantity of that type).
Starting from any tree, you must pick exactly one fruit from every tree (including the
start) while moving right, and you must stop when you reach a tree with a fruit type
your baskets cannot hold. Return the maximum number of fruits you can pick.
Equivalent: find the length of the longest contiguous subarray containing at most 2
distinct values.

Constraints: 1 <= fruits.length <= 1e5; 0 <= fruits[i] < fruits.length.

Example:
  Input:  fruits = [1,2,3,2,2]
  Output: 4
  Explanation: Pick [2,3,2,2]. Types {2,3} fit in two baskets; length 4.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every starting tree, then extend to the right adding fruit types to a set until a
third distinct type appears, recording the length. Each start can scan the whole array,
giving O(n^2) time and O(1)/O(3) space. For n = 1e5 this quadratic scan is too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
This is "longest subarray with at most 2 distinct elements". Use a sliding window with a
hashmap counting fruit type -> count inside the window. Expand right; whenever the map
has more than 2 keys, shrink from the left (decrement counts, removing keys that hit 0)
until only 2 types remain. Track the maximum window length. Each element enters and
leaves the window once, so it is O(n) time and O(1) extra space (at most 3 keys).
*/

import java.util.HashMap;
import java.util.Map;

class FruitIntoBasket {

    public int totalFruit(int[] fruits) {
        Map<Integer, Integer> count = new HashMap<>(); // fruitType -> count in window
        int left = 0, best = 0;
        for (int right = 0; right < fruits.length; right++) {
            count.merge(fruits[right], 1, Integer::sum); // add current fruit to window
            while (count.size() > 2) {                   // more than 2 basket types -> invalid
                int leftType = fruits[left];
                count.merge(leftType, -1, Integer::sum); // drop leftmost fruit
                if (count.get(leftType) == 0) count.remove(leftType);
                left++;
            }
            best = Math.max(best, right - left + 1);     // valid window length
        }
        return best;
    }

    public static void main(String[] args) {
        FruitIntoBasket s = new FruitIntoBasket();
        System.out.println(s.totalFruit(new int[]{1, 2, 3, 2, 2})); // 4
        System.out.println(s.totalFruit(new int[]{0, 1, 2, 2}));    // 3
        System.out.println(s.totalFruit(new int[]{1, 0, 1, 4, 1, 4, 1, 2, 3})); // 5
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (map holds at most 3 types).
   TIPS/GOTCHAS: Remove a key when its count drops to 0 so map.size() truly reflects distinct types. The window need not start at index 0 — sliding handles that automatically. */

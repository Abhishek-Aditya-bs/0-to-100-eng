/*
Problem 11: First Unique Number  [Arrays & Hashing | Medium]
LeetCode: 1429 - https://leetcode.com/problems/first-unique-number/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You have a queue of integers. Implement a FirstUnique class that supports:
  - FirstUnique(int[] nums): initializes the object with the numbers in the queue.
  - int showFirstUnique(): returns the value of the first unique integer of the queue,
    and returns -1 if there is no such integer.
  - void add(int value): inserts value into the queue.
"First unique" means the earliest-added value that currently appears exactly once.

Constraints:
  1 <= nums.length <= 10^5,  1 <= nums[i] <= 10^8,  1 <= value <= 10^8
  At most 50000 calls to showFirstUnique and add.

Example:
  Input:  ["FirstUnique","showFirstUnique","add","showFirstUnique","add","showFirstUnique","add","showFirstUnique"]
          [[[2,3,5]],[],[5],[],[2],[],[3],[]]
  Output: [null,2,null,2,null,3,null,-1]
  After adding 5,2,3 the counts of every value reach >=2, so finally -1.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach keeps the raw list of all values. On every showFirstUnique call I scan the
list from the front, and for each candidate I count how many times it occurs in the whole list,
returning the first one whose count is exactly 1. add just appends. This makes showFirstUnique
O(n^2) in the worst case (a linear scan, each needing a linear count), which is far too slow given
up to 50000 queries over a 100000-element queue.

--- OPTIMAL (how I'd explain it in an interview) ---
Keep a HashMap from value to its current frequency, plus an insertion-ordered structure
(LinkedHashMap or a deque) that preserves the order values first appeared. showFirstUnique walks
the ordered structure from the front, lazily popping any value whose count is no longer 1, and
returns the first survivor. Because each value can be popped at most once, the total popping work
is amortized O(1) per operation. add increments the frequency and appends if newly seen. Using a
LinkedHashMap<Integer,Boolean> mapping value -> isUnique lets us iterate insertion order cheaply.
*/

import java.util.*;

class FirstUniqueNumber {

    // Inner class implementing the required API.
    static class FirstUnique {
        // value -> frequency count seen so far
        private final Map<Integer, Integer> count = new HashMap<>();
        // value -> true if currently unique; insertion-ordered for "first" semantics
        private final LinkedHashMap<Integer, Boolean> order = new LinkedHashMap<>();

        FirstUnique(int[] nums) {
            for (int n : nums) add(n); // reuse add to build initial state
        }

        // Return earliest still-unique value, or -1 if none.
        int showFirstUnique() {
            // Iterate in insertion order; first entry flagged unique wins.
            for (Map.Entry<Integer, Boolean> e : order.entrySet()) {
                if (e.getValue()) return e.getKey();
            }
            return -1;
        }

        // Insert a value, updating frequency and uniqueness flag.
        void add(int value) {
            int c = count.merge(value, 1, Integer::sum); // increment frequency
            if (c == 1) {
                order.put(value, true);   // first time seen -> unique, preserve order
            } else {
                order.put(value, false);  // seen again -> no longer unique (key keeps original slot)
            }
        }
    }

    public static void main(String[] args) {
        FirstUnique fu = new FirstUnique(new int[]{2, 3, 5});
        System.out.println(fu.showFirstUnique()); // 2
        fu.add(5);
        System.out.println(fu.showFirstUnique()); // 2
        fu.add(2);
        System.out.println(fu.showFirstUnique()); // 3
        fu.add(3);
        System.out.println(fu.showFirstUnique()); // -1
    }
}

/* COMPLEXITY: add O(1) amortized; showFirstUnique O(k) where k = unique-prefix length (amortized O(1)
   if you pop dead entries). Space O(n). TIPS/GOTCHAS: LinkedHashMap.put on an existing key keeps its
   original insertion position, which is exactly the "first appeared" order we need. */

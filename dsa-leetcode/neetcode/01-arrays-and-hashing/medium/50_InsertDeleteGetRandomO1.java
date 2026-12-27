/*
Problem 50: Insert Delete GetRandom O(1)  [Arrays & Hashing | Medium]
LeetCode: 380 - https://leetcode.com/problems/insert-delete-getrandom-o1/

--- PROBLEM STATEMENT ---
Implement the RandomizedSet class:
  - RandomizedSet() initializes the object.
  - boolean insert(int val): inserts val if not present; returns true if inserted, false otherwise.
  - boolean remove(int val): removes val if present; returns true if removed, false otherwise.
  - int getRandom(): returns a random element from the current set; each element must have the SAME
    probability of being returned (getRandom is only called when the set is non-empty).
All three operations must run in AVERAGE O(1) time.
Constraints: -2^31 <= val <= 2^31 - 1; at most 2*10^5 calls; getRandom only when non-empty.
Example: insert(1)->true, remove(2)->false, insert(2)->true, getRandom()-> 1 or 2,
  remove(1)->true, insert(2)->false, getRandom()-> 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Back the set with a plain dynamic array (list). insert appends (after an O(n) membership scan),
getRandom picks a random index in O(1), but remove must locate the value (O(n)) and then delete it
which shifts elements (O(n)). Alternatively a HashSet gives O(1) insert/remove but cannot pick a
uniformly random element in O(1) because sets are not index-addressable. Either way one operation
breaks the O(1) requirement.

--- OPTIMAL (how I'd explain it in an interview) ---
Combine an ArrayList (for O(1) indexed random access) with a HashMap from value to its index in the
list. insert appends to the list and records its index. getRandom returns list.get(randomIndex).
The trick for O(1) remove: swap the element to delete with the LAST element of the list, update the
moved element's index in the map, then pop the last slot and erase the deleted value from the map.
Swapping with the tail avoids the O(n) shift, so all three operations are average O(1).
*/

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

class InsertDeleteGetRandomO1 {

    // The actual interview-named class:
    static class RandomizedSet {
        private final List<Integer> values;       // stores elements for O(1) random index access
        private final Map<Integer, Integer> index; // value -> its position in 'values'
        private final Random rand;

        public RandomizedSet() {
            values = new ArrayList<>();
            index = new HashMap<>();
            rand = new Random();
        }

        public boolean insert(int val) {
            if (index.containsKey(val)) return false; // already present
            index.put(val, values.size());           // new element goes to the end
            values.add(val);
            return true;
        }

        public boolean remove(int val) {
            Integer pos = index.get(val);
            if (pos == null) return false;            // not present

            int lastVal = values.get(values.size() - 1);
            // Move the last element into the slot of the one being removed
            values.set(pos, lastVal);
            index.put(lastVal, pos);
            // Drop the now-duplicated tail and erase the removed value's mapping
            values.remove(values.size() - 1);
            index.remove(val);
            return true;
        }

        public int getRandom() {
            // Uniform pick over current elements via a random list index
            return values.get(rand.nextInt(values.size()));
        }
    }

    public static void main(String[] args) {
        RandomizedSet set = new RandomizedSet();
        System.out.println(set.insert(1)); // true
        System.out.println(set.remove(2)); // false
        System.out.println(set.insert(2)); // true
        System.out.println(set.getRandom()); // 1 or 2
        System.out.println(set.remove(1)); // true
        System.out.println(set.insert(2)); // false (already present)
        System.out.println(set.getRandom()); // 2
    }
}

/* COMPLEXITY: Time O(1) average for insert/remove/getRandom; Space O(n) for the list + map.
   TIPS/GOTCHAS: The swap-with-last trick is the crux of O(1) remove - remember to update the moved
   element's index in the map BEFORE popping the tail, and remove the deleted key from the map. */

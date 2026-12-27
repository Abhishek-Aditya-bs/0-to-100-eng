/*
Problem 85: Design Phone Directory  [Arrays & Hashing | Medium]
LeetCode: 379 - https://leetcode.com/problems/design-phone-directory/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a phone directory that manages `maxNumbers` slots labeled 0..maxNumbers-1.
  - PhoneDirectory(int maxNumbers): initialize with maxNumbers available slots.
  - int get(): provide any number that is not currently assigned; return -1 if none available.
  - boolean check(int number): return true if the slot `number` is currently available.
  - void release(int number): recycle the slot `number`, making it available again.
Constraints: 1 <= maxNumbers <= 10^4; 0 <= number < maxNumbers; up to ~2*10^4 calls total.

Worked example:
  ops:  ["PhoneDirectory","get","get","check","get","check","release","check"]
  args: [[3],[],[],[2],[],[2],[2],[2]]
  out:  [null, 0, 1, true, 2, false, null, true]
  (get() returns available numbers; check(2) true until get() takes it, false after, true again post-release.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Keep a boolean[] used of size maxNumbers. get() scans the array from the start for the first
false slot, marks it used, and returns it -> O(maxNumbers) per get. check() is O(1) by reading the
flag, and release() is O(1) by clearing the flag. The weakness is get(): repeatedly scanning the
whole array for a free slot is linear time and slow when most slots are taken.

--- OPTIMAL (how I'd explain it in an interview) ---
Maintain an explicit pool of available numbers. Use a Queue (or stack) holding every free slot,
plus a HashSet of the available slots for O(1) check. get() polls a number from the queue, removes
it from the available set, and returns it (-1 if empty) -> O(1). check() just queries the set -> O(1).
release() guards against double-release (only act if the number is NOT currently available), then
adds it back to both the queue and the set -> O(1). This makes all three operations O(1).
*/

import java.util.*;

class DesignPhoneDirectory {

    static class PhoneDirectory {
        private final Queue<Integer> available; // pool of free numbers, for O(1) get()
        private final Set<Integer> freeSet;     // mirror of pool, for O(1) check()/release guard

        public PhoneDirectory(int maxNumbers) {
            available = new LinkedList<>();
            freeSet = new HashSet<>();
            for (int i = 0; i < maxNumbers; i++) { // initially all slots are free
                available.offer(i);
                freeSet.add(i);
            }
        }

        // Hand out any free number, or -1 if the pool is empty.
        public int get() {
            if (available.isEmpty()) return -1;
            int num = available.poll();
            freeSet.remove(num); // now assigned
            return num;
        }

        // True if the slot is currently free.
        public boolean check(int number) {
            return freeSet.contains(number);
        }

        // Recycle a slot; ignore if it is already free (prevents duplicates in the pool).
        public void release(int number) {
            if (freeSet.contains(number)) return; // already available, nothing to do
            freeSet.add(number);
            available.offer(number);
        }
    }

    public static void main(String[] args) {
        PhoneDirectory dir = new PhoneDirectory(3);
        System.out.println(dir.get());      // 0 (any available; FIFO gives 0)
        System.out.println(dir.get());      // 1
        System.out.println(dir.check(2));   // true
        System.out.println(dir.get());      // 2
        System.out.println(dir.check(2));   // false
        dir.release(2);                     // recycle 2
        System.out.println(dir.check(2));   // true
    }
}

/* COMPLEXITY: Time O(1) for get/check/release; O(maxNumbers) construction. Space O(maxNumbers).
   TIPS/GOTCHAS: Guard release() against releasing an already-free number, else the queue gets duplicates
   and get() could hand out the same slot twice. The exact number returned by get() is unspecified (any free
   one is valid); a queue makes it deterministic FIFO. */

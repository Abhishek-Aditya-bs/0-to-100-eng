/*
Problem 01: LFU Cache  [Linked List | Hard]
LeetCode: 460 - https://leetcode.com/problems/lfu-cache/

--- PROBLEM STATEMENT ---
Design and implement a data structure for a Least Frequently Used (LFU) cache.

Implement the LFUCache class:
  - LFUCache(int capacity)  Initializes the object with the capacity of the data structure.
  - int get(int key)        Gets the value of the key if present, else returns -1.
  - void put(int key, int value)  Updates the value of the key if present, or inserts the
                            key if not. When the cache reaches its capacity, it should
                            invalidate and remove the LEAST FREQUENTLY USED key before
                            inserting a new item. For a tie (multiple keys with the same
                            lowest use frequency), the LEAST RECENTLY USED key is removed.

To determine the least frequently used key, a "use counter" is maintained per key. The use
counter is incremented when get OR put is called on the key. The counter resets to 1 only
when an item is removed and re-inserted (a brand-new insertion starts at frequency 1).

get and put must each run in O(1) average time complexity.

Constraints:
  1 <= capacity <= 1e4
  0 <= key <= 1e5
  0 <= value <= 1e9
  At most 2 * 1e5 calls to get and put.

Example:
  Input:
    LFUCache cache = new LFUCache(2);
    cache.put(1, 1);   // cache={1:1}                      freq: 1->1
    cache.put(2, 2);   // cache={1:1, 2:2}                 freq: 1->1, 2->1
    cache.get(1);      // returns 1; 1 now freq 2          freq: 1->2, 2->1
    cache.put(3, 3);   // capacity full, evict key 2 (lowest freq=1). cache={1:1, 3:3}
    cache.get(2);      // returns -1 (not found)
    cache.get(3);      // returns 3; 3 now freq 2          freq: 1->2, 3->2
    cache.put(4, 4);   // tie at freq 2 between 1 and 3; 1 is LRU among them -> evict 1.
                       // cache={3:3, 4:4}
    cache.get(1);      // returns -1
    cache.get(3);      // returns 3
    cache.get(4);      // returns 4
  Output: 1, -1, 3, -1, 3, 4

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Store every key in a single HashMap mapping key -> (value, frequency, lastUsedTimestamp).
On eviction, scan all entries to find the one with the smallest frequency, breaking ties by
the oldest timestamp, then remove it. get/put themselves are O(1) for the lookup, but the
eviction scan is O(n) over the cache size, so heavy-eviction workloads degrade to O(n) per
put. This is simple but fails the O(1) requirement.

--- OPTIMAL (how I'd explain it in an interview) ---
Keep two maps: keyToNode (key -> a node holding value+freq) and freqToList (freq -> a
doubly-linked list / LinkedHashSet of keys at that frequency, ordered by recency). Track a
running minFreq. On access, remove the key from its current freq bucket, bump its freq, and
append it to the freq+1 bucket; if the old bucket was minFreq and became empty, increment
minFreq. On insert at capacity, evict the front (oldest) key of the freqToList[minFreq]
bucket, then add the new key at freq 1 and set minFreq = 1. LinkedHashSet gives O(1)
insert/remove while preserving insertion (recency) order, so every operation is O(1).

I/O note: this is a Design problem, so the solution class IS the LFUCache API; main() exercises it.
*/

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;

class LFUCache {
    private final int capacity;          // max number of keys allowed
    private int minFreq;                 // smallest frequency currently present in the cache
    private final Map<Integer, Integer> keyToVal;   // key -> value
    private final Map<Integer, Integer> keyToFreq;  // key -> current use frequency
    // freq -> set of keys at that frequency, ordered by insertion (= recency, oldest first)
    private final Map<Integer, LinkedHashSet<Integer>> freqToKeys;

    public LFUCache(int capacity) {
        this.capacity = capacity;
        this.minFreq = 0;
        this.keyToVal = new HashMap<>();
        this.keyToFreq = new HashMap<>();
        this.freqToKeys = new HashMap<>();
    }

    public int get(int key) {
        if (!keyToVal.containsKey(key)) return -1; // miss
        bumpFrequency(key);                        // touching a key raises its frequency
        return keyToVal.get(key);
    }

    public void put(int key, int value) {
        if (capacity <= 0) return;                 // degenerate cache holds nothing

        if (keyToVal.containsKey(key)) {           // existing key: update value + bump freq
            keyToVal.put(key, value);
            bumpFrequency(key);
            return;
        }

        if (keyToVal.size() >= capacity) {         // full -> evict LFU (LRU on tie)
            // The oldest key in the minFreq bucket is the LFU + LRU victim.
            LinkedHashSet<Integer> minBucket = freqToKeys.get(minFreq);
            int evict = minBucket.iterator().next(); // first inserted = least recently used
            minBucket.remove(evict);
            keyToVal.remove(evict);
            keyToFreq.remove(evict);
        }

        // Insert the brand-new key at frequency 1; min frequency is now 1.
        keyToVal.put(key, value);
        keyToFreq.put(key, 1);
        freqToKeys.computeIfAbsent(1, k -> new LinkedHashSet<>()).add(key);
        minFreq = 1;
    }

    // Move key from its current freq bucket to freq+1 bucket, maintaining minFreq.
    private void bumpFrequency(int key) {
        int freq = keyToFreq.get(key);
        keyToFreq.put(key, freq + 1);

        LinkedHashSet<Integer> oldBucket = freqToKeys.get(freq);
        oldBucket.remove(key);                     // detach from old frequency
        if (oldBucket.isEmpty()) {
            freqToKeys.remove(freq);
            if (minFreq == freq) minFreq++;        // old bucket was the minimum and is now gone
        }

        // Append to the higher frequency bucket (becomes most-recently-used there).
        freqToKeys.computeIfAbsent(freq + 1, k -> new LinkedHashSet<>()).add(key);
    }

    public static void main(String[] args) {
        LFUCache cache = new LFUCache(2);
        cache.put(1, 1);
        cache.put(2, 2);
        System.out.println(cache.get(1)); // 1
        cache.put(3, 3);                   // evicts key 2
        System.out.println(cache.get(2)); // -1
        System.out.println(cache.get(3)); // 3
        cache.put(4, 4);                   // evicts key 1 (LRU among freq-2 keys)
        System.out.println(cache.get(1)); // -1
        System.out.println(cache.get(3)); // 3
        System.out.println(cache.get(4)); // 4
        // Expected: 1, -1, 3, -1, 3, 4
    }
}

/* COMPLEXITY: Time O(1) average for get and put, Space O(capacity).
   TIPS/GOTCHAS: Reset minFreq=1 on every fresh insert; only increment minFreq when the
   emptied bucket equals the current minFreq. LinkedHashSet keeps O(1) ops AND recency order. */

/*
Problem 43: Design HashMap  [Arrays & Hashing | Easy]
LeetCode: 706 - https://leetcode.com/problems/design-hashmap/

--- PROBLEM STATEMENT ---
Design a HashMap without using any built-in hash table libraries. Implement MyHashMap:
  - void put(key, value)  Insert (key, value); if key exists, update its value.
  - int get(key)          Return the value mapped to key, or -1 if key is absent.
  - void remove(key)      Remove key and its value if present.

Constraints:
  0 <= key, value <= 10^6
  At most 10^4 calls to put, get, and remove.

Example:
  put(1,1); put(2,2); get(1) -> 1; get(3) -> -1;
  put(2,1); get(2) -> 1; remove(2); get(2) -> -1

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Since keys are bounded by 10^6, the simplest design is a direct-address int array of size
10^6+1 initialized to -1, where index = key holds the value. put writes the value, get reads
it, remove resets to -1. Every operation is O(1) but it always allocates ~4MB even for a few
entries, which is memory-wasteful and won't generalize to unbounded keys.

--- OPTIMAL (how I'd explain it in an interview) ---
I use separate chaining: an array of buckets, each a linked list of (key, value) nodes. A hash
(key modulo a prime bucket count) selects a bucket; within it I scan the short chain. put either
updates an existing node or prepends a new one, get returns the matching value or -1, and remove
unlinks the node. Expected O(1) per operation with low load factor, and memory scales with the
number of stored entries.
*/

class DesignHashMap {
    // Linked-list node storing a key and its value.
    private static class Node {
        int key, value;
        Node next;
        Node(int key, int value, Node next) { this.key = key; this.value = value; this.next = next; }
    }

    private final Node[] buckets;
    private static final int CAPACITY = 769; // prime bucket count to reduce collisions

    DesignHashMap() {
        buckets = new Node[CAPACITY];
    }

    private int hash(int key) {
        return key % CAPACITY;
    }

    public void put(int key, int value) {
        int idx = hash(key);
        // If key already exists in this chain, update its value in place.
        for (Node cur = buckets[idx]; cur != null; cur = cur.next) {
            if (cur.key == key) {
                cur.value = value;
                return;
            }
        }
        // New key: prepend to the chain head.
        buckets[idx] = new Node(key, value, buckets[idx]);
    }

    public int get(int key) {
        int idx = hash(key);
        for (Node cur = buckets[idx]; cur != null; cur = cur.next) {
            if (cur.key == key) return cur.value; // found
        }
        return -1; // absent
    }

    public void remove(int key) {
        int idx = hash(key);
        Node cur = buckets[idx], prev = null;
        while (cur != null) {
            if (cur.key == key) {
                if (prev == null) buckets[idx] = cur.next; // remove head
                else prev.next = cur.next;                 // unlink interior node
                return;
            }
            prev = cur;
            cur = cur.next;
        }
    }

    public static void main(String[] args) {
        DesignHashMap map = new DesignHashMap();
        map.put(1, 1);
        map.put(2, 2);
        System.out.println(map.get(1)); // 1
        System.out.println(map.get(3)); // -1
        map.put(2, 1);
        System.out.println(map.get(2)); // 1
        map.remove(2);
        System.out.println(map.get(2)); // -1
    }
}

/* COMPLEXITY: Time O(1) average / O(n) worst per op, Space O(n).  TIPS/GOTCHAS: get returns -1
   for missing keys; put must UPDATE an existing key rather than insert a duplicate node. */

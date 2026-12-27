/*
Problem 42: Design HashSet  [Arrays & Hashing | Easy]
LeetCode: 705 - https://leetcode.com/problems/design-hashset/

--- PROBLEM STATEMENT ---
Design a HashSet without using any built-in hash table libraries. Implement MyHashSet:
  - void add(key)      Inserts key into the set.
  - boolean contains(key)  Returns whether key is present.
  - void remove(key)   Removes key if present (does nothing otherwise).

Constraints:
  0 <= key <= 10^6
  At most 10^4 calls to add, remove, and contains.

Example:
  add(1); add(2); contains(1) -> true; contains(3) -> false;
  add(2); contains(2) -> true; remove(2); contains(2) -> false

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Because keys are bounded by 10^6, the simplest design is a single boolean array of size 10^6+1
where index = key. add sets the flag true, remove sets it false, contains reads the flag. All
operations are O(1) but it always allocates ~1MB regardless of how many keys are stored, which
is wasteful when only a few keys are added. It also wouldn't generalize to unbounded keys.

--- OPTIMAL (how I'd explain it in an interview) ---
I implement separate chaining: an array of buckets where each bucket is a linked list. A hash
function (key modulo a prime number of buckets) maps a key to a bucket; within the bucket I scan
the small chain for the key. This gives expected O(1) per operation when the load factor stays
low and uses memory proportional to the number of stored keys, generalizing to any key range.
*/

class DesignHashSet {
    // Node for the singly linked list inside each bucket.
    private static class Node {
        int key;
        Node next;
        Node(int key, Node next) { this.key = key; this.next = next; }
    }

    private final Node[] buckets;
    private static final int CAPACITY = 769; // a prime to spread keys and reduce collisions

    DesignHashSet() {
        buckets = new Node[CAPACITY];
    }

    // Map a key to a bucket index.
    private int hash(int key) {
        return key % CAPACITY;
    }

    public void add(int key) {
        int idx = hash(key);
        // Skip if key already present in this bucket's chain.
        for (Node cur = buckets[idx]; cur != null; cur = cur.next) {
            if (cur.key == key) return;
        }
        // Prepend new node to the chain head (O(1) insert).
        buckets[idx] = new Node(key, buckets[idx]);
    }

    public void remove(int key) {
        int idx = hash(key);
        Node cur = buckets[idx], prev = null;
        while (cur != null) {
            if (cur.key == key) {
                if (prev == null) buckets[idx] = cur.next; // removing the head
                else prev.next = cur.next;                 // unlink middle/tail node
                return;
            }
            prev = cur;
            cur = cur.next;
        }
    }

    public boolean contains(int key) {
        int idx = hash(key);
        for (Node cur = buckets[idx]; cur != null; cur = cur.next) {
            if (cur.key == key) return true; // found in chain
        }
        return false;
    }

    public static void main(String[] args) {
        DesignHashSet set = new DesignHashSet();
        set.add(1);
        set.add(2);
        System.out.println(set.contains(1)); // true
        System.out.println(set.contains(3)); // false
        set.add(2);
        System.out.println(set.contains(2)); // true
        set.remove(2);
        System.out.println(set.contains(2)); // false
    }
}

/* COMPLEXITY: Time O(1) average / O(n) worst per op, Space O(n).  TIPS/GOTCHAS: Use a prime
   bucket count; handle head-removal (prev == null) carefully and dedupe on add. */

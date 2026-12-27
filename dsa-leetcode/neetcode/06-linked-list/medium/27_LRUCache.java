/*
Problem 27: LRU Cache  [Linked List | Medium]
LeetCode: 146 - https://leetcode.com/problems/lru-cache/

--- PROBLEM STATEMENT ---
Design a data structure for a Least Recently Used (LRU) cache. Implement LRUCache:
  - LRUCache(int capacity): initialize with positive capacity.
  - int get(int key): return the value if the key exists, else -1. Counts as a use.
  - void put(int key, int value): insert/update. If over capacity after insert,
    evict the least recently used key.
Both get and put must run in O(1) average time.
Constraints: 1 <= capacity <= 3000; 0 <= key,value <= 10^4; up to 2*10^5 calls.

Example:
  LRUCache c = new LRUCache(2);
  c.put(1,1); c.put(2,2); c.get(1) -> 1;
  c.put(3,3) evicts key 2; c.get(2) -> -1;
  c.put(4,4) evicts key 1; c.get(1) -> -1; c.get(3) -> 3; c.get(4) -> 4

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Keep entries in an array or singly linked list and store a "last used" timestamp/
order with each. get scans for the key, and eviction scans the whole structure for
the oldest entry. Lookups and eviction are O(n) each, which fails the O(1)
requirement once the call count is large.

--- OPTIMAL (how I'd explain it in an interview) ---
Combine a HashMap (key -> node) for O(1) lookup with a doubly linked list ordered by
recency: most-recently-used at the head, least at the tail. On get/put we unlink the
node and re-insert it at the head in O(1). On eviction we drop the tail node and its
map entry. Sentinel head/tail dummy nodes remove null-edge handling. Map gives O(1)
find, the doubly linked list gives O(1) reorder/evict -> both ops are O(1).
*/

import java.util.HashMap;
import java.util.Map;

class LRUCache {
    // Doubly linked list node holding the key (needed for eviction map cleanup).
    private static class Node {
        int key, val;
        Node prev, next;
        Node(int k, int v) { key = k; val = v; }
    }

    private final int capacity;
    private final Map<Integer, Node> map = new HashMap<>();
    private final Node head = new Node(0, 0); // sentinel: most-recent side
    private final Node tail = new Node(0, 0); // sentinel: least-recent side

    public LRUCache(int capacity) {
        this.capacity = capacity;
        head.next = tail;   // empty list: head <-> tail
        tail.prev = head;
    }

    public int get(int key) {
        Node node = map.get(key);
        if (node == null) return -1;
        moveToFront(node);  // mark as most recently used
        return node.val;
    }

    public void put(int key, int value) {
        Node node = map.get(key);
        if (node != null) {            // update existing + promote
            node.val = value;
            moveToFront(node);
            return;
        }
        if (map.size() == capacity) {  // evict LRU (node before tail)
            Node lru = tail.prev;
            remove(lru);
            map.remove(lru.key);
        }
        Node fresh = new Node(key, value);
        map.put(key, fresh);
        addFront(fresh);
    }

    // ---- doubly linked list helpers ----
    private void remove(Node n) {      // unlink n from the list
        n.prev.next = n.next;
        n.next.prev = n.prev;
    }
    private void addFront(Node n) {    // insert n right after head sentinel
        n.next = head.next;
        n.prev = head;
        head.next.prev = n;
        head.next = n;
    }
    private void moveToFront(Node n) { // remove then re-add at front
        remove(n);
        addFront(n);
    }

    public static void main(String[] args) {
        LRUCache c = new LRUCache(2);
        c.put(1, 1);
        c.put(2, 2);
        System.out.println(c.get(1)); // 1
        c.put(3, 3);                   // evicts key 2
        System.out.println(c.get(2)); // -1
        c.put(4, 4);                   // evicts key 1
        System.out.println(c.get(1)); // -1
        System.out.println(c.get(3)); // 3
        System.out.println(c.get(4)); // 4
    }
}

/* COMPLEXITY: Time O(1) average per get/put, Space O(capacity).
   TIPS/GOTCHAS: Store the key inside the node so eviction can clean the map. Use
   sentinel head/tail so add/remove never touch null. Check size==capacity before add. */

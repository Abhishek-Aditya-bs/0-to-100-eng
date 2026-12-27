/*
Problem 50: Operations On Tree  [Trees | Medium]
LeetCode: 1993 - https://leetcode.com/problems/operations-on-tree/

--- PROBLEM STATEMENT ---
Design a data structure for a tree of n nodes numbered 0..n-1, given as a parent array where
parent[i] is the parent of node i (parent[0] = -1, the root). Implement LockingTree with:
  - LockingTree(int[] parent): initialize the tree.
  - lock(int num, int user): if node num is unlocked, lock it for 'user' and return true;
    else return false.
  - unlock(int num, int user): if node num is locked by the SAME user, unlock it and return
    true; else return false.
  - upgrade(int num, int user): lock node num for 'user' and unlock ALL descendants, ONLY if
    (a) num is currently unlocked, (b) at least one descendant is locked, and (c) no ANCESTOR
    of num is locked. Return true if performed, else false.
Constraints: n in [2, 2000]; up to 2000 calls total across the three operations.
Example:
  LockingTree([-1,0,0,1,1,2,2]); lock(2,2)->true; unlock(2,3)->false;
  unlock(2,2)->true; lock(4,5)->true; upgrade(0,1)->true; lock(0,1)->false.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive design recomputes relationships on demand: for upgrade, walk up via the parent array
to check ancestors (O(depth)) and, to find descendants, scan ALL nodes each time asking
"is my ancestor num?" by walking each node's parent chain — that's O(n*depth) per upgrade.
lock/unlock themselves are trivial O(1) flips of a state array. The descendant scan is the
costly part if done by repeated upward walks.

--- OPTIMAL (how I'd explain it in an interview) ---
Store lockedBy[node] (-1 if unlocked, else userId) and a children adjacency list built once
from the parent array. lock/unlock are O(1) checks/updates on lockedBy. For upgrade: walk up
parents to confirm no ancestor is locked (O(depth)); then BFS/DFS the children list to test
if any descendant is locked AND simultaneously collect them; if both conditions hold, set
lockedBy[num]=user and clear lockedBy on every descendant. Each upgrade is O(subtree size),
which is optimal since you must touch every unlocked descendant.
*/

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;

class OperationsOnTree {
    private final int[] parent;          // parent[i] = parent of node i
    private final int[] lockedBy;        // -1 unlocked, else owning user id
    private final List<List<Integer>> children;

    public OperationsOnTree(int[] parent) {
        this.parent = parent;
        int n = parent.length;
        this.lockedBy = new int[n];
        java.util.Arrays.fill(lockedBy, -1);     // everything starts unlocked
        this.children = new ArrayList<>();
        for (int i = 0; i < n; i++) children.add(new ArrayList<>());
        for (int i = 1; i < n; i++) children.get(parent[i]).add(i); // build adjacency once
    }

    public boolean lock(int num, int user) {
        if (lockedBy[num] != -1) return false;   // already locked
        lockedBy[num] = user;
        return true;
    }

    public boolean unlock(int num, int user) {
        if (lockedBy[num] != user) return false; // must be locked by the same user
        lockedBy[num] = -1;
        return true;
    }

    public boolean upgrade(int num, int user) {
        if (lockedBy[num] != -1) return false;   // (a) num must be unlocked

        // (c) no ancestor may be locked.
        for (int p = parent[num]; p != -1; p = parent[p]) {
            if (lockedBy[p] != -1) return false;
        }

        // (b) at least one descendant must be locked; collect locked descendants via BFS.
        boolean hasLockedDescendant = false;
        List<Integer> lockedDescendants = new ArrayList<>();
        Queue<Integer> q = new ArrayDeque<>();
        q.add(num);
        while (!q.isEmpty()) {
            int cur = q.poll();
            for (int c : children.get(cur)) {
                if (lockedBy[c] != -1) {
                    hasLockedDescendant = true;
                    lockedDescendants.add(c);
                }
                q.add(c);
            }
        }
        if (!hasLockedDescendant) return false;

        // Perform the upgrade: lock num, unlock every locked descendant.
        lockedBy[num] = user;
        for (int d : lockedDescendants) lockedBy[d] = -1;
        return true;
    }

    public static void main(String[] args) {
        OperationsOnTree t = new OperationsOnTree(new int[]{-1, 0, 0, 1, 1, 2, 2});
        System.out.println("lock(2,2)   -> " + t.lock(2, 2));     // true
        System.out.println("unlock(2,3) -> " + t.unlock(2, 3));   // false (wrong user)
        System.out.println("unlock(2,2) -> " + t.unlock(2, 2));   // true
        System.out.println("lock(4,5)   -> " + t.lock(4, 5));     // true
        System.out.println("upgrade(0,1)-> " + t.upgrade(0, 1));  // true (descendant 4 locked)
        System.out.println("lock(0,1)   -> " + t.lock(0, 1));     // false (now locked by 1)
    }
}

/* COMPLEXITY: lock/unlock O(1); upgrade O(depth + subtree size). Space O(n) for children list.
   TIPS/GOTCHAS: upgrade needs ALL THREE conditions; verify ancestors via parent walk and
   descendants via BFS/DFS over the prebuilt children adjacency, not repeated upward scans. */

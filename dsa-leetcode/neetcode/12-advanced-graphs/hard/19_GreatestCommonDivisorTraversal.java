/*
Problem 19: Greatest Common Divisor Traversal  [Advanced Graphs | Hard]
LeetCode: 2709 - https://leetcode.com/problems/greatest-common-divisor-traversal/

--- PROBLEM STATEMENT ---
You are given a 0-indexed integer array nums. You may travel between indices i
and j if and only if gcd(nums[i], nums[j]) > 1 (they share a common prime
factor). Return true if for EVERY pair of indices (i, j) you can travel from i
to j through a sequence of such moves; otherwise return false. (I.e. the index
graph is fully connected.)
Constraints: 1 <= nums.length <= 1e5; 1 <= nums[i] <= 1e5.

Worked Example:
  Input:  nums = [2, 3, 6]
  Output: true
  (0<->2 via gcd(2,6)=2, 1<->2 via gcd(3,6)=3, so all indices connected.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach builds an explicit graph: for every pair (i, j) compute
gcd(nums[i], nums[j]) and add an edge if > 1, then run a connectivity check
(BFS/DFS/Union-Find). Computing gcd for all O(n^2) pairs with n up to 1e5 is
~1e10 operations - far too slow and the dense graph wastes memory.

--- OPTIMAL (how I'd explain it in an interview) ---
Two numbers are connected iff they share a prime factor, so model PRIMES as
intermediary nodes. Use Union-Find over n indices plus a slot per prime: for each
number, factorize it into its distinct primes and union the index with each of
its prime "nodes". Numbers sharing a prime end up in the same set transitively.
After processing all numbers, the whole array is traversable iff every index
belongs to a single component. Factorize quickly via smallest-prime-factor sieve
(or trial division up to sqrt). Special case: if n == 1 it's trivially true; if
any value is 1 (no prime factors) and n > 1, it can never connect -> false.
*/

class GreatestCommonDivisorTraversal {

    // Union-Find with union by size and path compression.
    static class DSU {
        int[] parent, size;
        DSU(int n) {
            parent = new int[n];
            size = new int[n];
            for (int i = 0; i < n; i++) { parent[i] = i; size[i] = 1; }
        }
        int find(int x) {
            while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x]; }
            return x;
        }
        void union(int a, int b) {
            int ra = find(a), rb = find(b);
            if (ra == rb) return;
            if (size[ra] < size[rb]) { int t = ra; ra = rb; rb = t; }
            parent[rb] = ra;
            size[ra] += size[rb];
        }
    }

    public boolean canTraverseAllPairs(int[] nums) {
        int n = nums.length;
        if (n == 1) return true;                 // single element: trivially connected

        int maxVal = 0;
        for (int v : nums) {
            if (v == 1) return false;            // 1 has no prime factor -> isolated
            maxVal = Math.max(maxVal, v);
        }

        // Smallest-prime-factor sieve up to maxVal for fast factorization.
        int[] spf = new int[maxVal + 1];
        for (int i = 2; i <= maxVal; i++) {
            if (spf[i] == 0) {                   // i is prime
                for (int j = i; j <= maxVal; j += i) {
                    if (spf[j] == 0) spf[j] = i;
                }
            }
        }

        // DSU over [0..n-1] indices, plus a slot for every prime value [n .. n+maxVal].
        DSU dsu = new DSU(n + maxVal + 1);

        for (int i = 0; i < n; i++) {
            int x = nums[i];
            while (x > 1) {                       // factor x into distinct primes
                int p = spf[x];
                dsu.union(i, n + p);              // connect index i to prime-node for p
                while (x % p == 0) x /= p;        // strip out all copies of p
            }
        }

        // All indices connected iff they share one root.
        int root = dsu.find(0);
        for (int i = 1; i < n; i++) {
            if (dsu.find(i) != root) return false;
        }
        return true;
    }

    public static void main(String[] args) {
        GreatestCommonDivisorTraversal s = new GreatestCommonDivisorTraversal();
        System.out.println(s.canTraverseAllPairs(new int[]{2, 3, 6}));   // true
        System.out.println(s.canTraverseAllPairs(new int[]{3, 9, 5}));   // false
        System.out.println(s.canTraverseAllPairs(new int[]{4, 3, 12, 8})); // true
    }
}

/* COMPLEXITY: Time O(maxVal log log maxVal + n log maxVal) with sieve; Space O(maxVal + n).
   TIPS/GOTCHAS: Union indices with PRIME nodes, not with each other directly. A
   value of 1 (with n>1) instantly fails. Strip duplicate prime factors. */

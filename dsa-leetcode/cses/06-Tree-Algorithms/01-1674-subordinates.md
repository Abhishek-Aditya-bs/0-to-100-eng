# 01. Subordinates

> **CSES 1674** · [Task page](https://cses.fi/problemset/task/1674)
> **Difficulty** ★★☆☆☆ · **Pattern** Subtree-size DP, one upward pass
> **LeetCode cousin** Number of Nodes in the Sub-Tree With the Same Label (1519)
> **Harness** FastIO required

---

## 1. The problem

A company of `n` employees forms a rooted tree: employee 1 is the
general director, and every other employee names exactly one direct
boss. For each employee, count how many people sit somewhere below
them in the hierarchy — not just direct reports, the whole subtree.

**Input** — line 1 holds `n`. Line 2 holds `n-1` integers: the direct
boss of employees `2, 3, …, n` in that order.

**Output** — `n` integers: for each employee `1 … n`, the number of
their subordinates.

| Quantity | Range |
|---|---|
| `n` (employees) | `1 ≤ n ≤ 2·10⁵` |
| Boss of employee `i` | any employee, tree rooted at 1 |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input
5
1 1 2 3

Output
4 1 1 0 0
```

Employee 1 is boss of 2 and 3; 2 is boss of 4; 3 is boss of 5. So 1
sits above everybody (4 subordinates), 2 sits above only 4, 3 sits
above only 5, and the two leaves have none.

---

## 2. What is really being asked

**Strip the company story and this is "print `subtree_size(v) - 1`
for every `v`".** Subordinates of `v` are exactly the nodes in `v`'s
subtree other than `v` itself. There is no cleverness hiding here —
the whole problem is computing all `n` subtree sizes in one pass.

**Subtree size is the canonical subtree DP.** The recurrence is one
line:

```
sz[v] = 1 + Σ sz[c]   for every child c of v
```

**Read it as:** a node's subtree holds itself plus everything in its
children's subtrees, and those pieces are disjoint so they just add.

- `sz[v]` — number of nodes in the subtree rooted at `v`
- `Σ` — sum over all direct children

**The real exam question is the order of evaluation.** A child must
be finished before its parent is touched. Recursion gives that order
for free — and on a path-shaped tree with `n = 2·10⁵` it also gives a
`StackOverflowError`. The skill being tested is producing that order
*without* the call stack.

---

## 3. Brute force

**The honest first idea.** For each employee `u`, walk up the boss
chain from `u` to the root and increment a counter at every ancestor
you pass.

**Cost.** Time `O(n · depth)`, space `O(n)`. On a balanced tree the
depth is `log n` and you survive; the CSES tests are not balanced.

```
worst case: a single chain, depth = n
n = 2·10⁵  ⇒  n · depth = 4·10¹⁰ operations
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the chain test turns `O(n · depth)` into `O(n²)`, and
CSES always ships the chain test for a tree problem. Assume depth is
`n` until the statement promises otherwise.

- `depth` — longest root-to-leaf path length, up to `n - 1` here

---

## 4. Optimal approach

**The core trick: BFS order, then walk it backwards.** A BFS from the
root lists every parent before any of its children. Reverse that list
and you get an order in which every child is visited before its
parent — exactly the order the DP needs, with no recursion at all.

```
tree                     BFS order (parents first)

      1                  [ 1, 2, 3, 4, 5 ]
     / \                          │
    2   3                 reverse ▼
    |   |\                [ 5, 4, 3, 2, 1 ]
    4   5 6
                   process 5 → sz[3] += 1
                   process 4 → sz[2] += 1
                   process 3 → sz[1] += sz[3]
                   process 2 → sz[1] += sz[2]
                   (root 1 needs no push)

      sz  1:6  2:2  3:3  4:1  5:1  6:1
      ans 1:5  2:1  3:2  4:0  5:0  6:0
```

**Read it as:** each node hands its finished subtree size up to its
parent exactly once, so the whole DP costs one addition per edge.

**Why not recursion?** A recursive `dfs(v)` is three lines shorter and
dies on the chain test: the JVM default stack is ~512 kB, roughly
`10⁴` frames, and this problem allows depth `2·10⁵`. Toolkit §4.3
Fix B (explicit order, no call stack) is what this file uses — it is
judge-independent and costs a visible `int[n]`, not an invisible limit.

**Storing children without objects — CSR.** `ArrayList<Integer>[]`
costs an object header and boxing per edge. Two flat `int[]`s do it:

```
head[v] = start index of v's children inside kid[]
kid[]   = all children, grouped by parent, length n-1

children of v  =  kid[head[v] .. head[v+1]-1]
```

**Read it as:** counting-sort the edges by parent, so every child list
is a contiguous slice of one array — the layout a columnar store uses
instead of a list of row objects.

**The algorithm.**

1. Read `par[2..n]` and tally `deg[par[i]]`.
2. Prefix-sum `deg` into `head`, then scatter each `i` into `kid`.
3. BFS from node 1 into `order[0..n-1]` using an `int[]` queue.
4. Set `sz[v] = 1` for all `v`.
5. For `i = n-1` down to `1`: let `v = order[i]`, do
   `sz[par[v]] += sz[v]`. Index 0 is the root, which has no parent.
6. Print `sz[v] - 1` for `v = 1 … n`.

**Invariant.** When step 5 reads `order[i]`, every node that appears
later in BFS order has already been folded into its parent, so
`sz[order[i]]` is final and complete.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] par = new int[n + 1];
        int[] deg = new int[n + 2];
        for (int i = 2; i <= n; i++) {
            par[i] = io.nextInt();
            deg[par[i]]++;
        }

        // CSR children lists: kid[head[v] .. head[v+1]-1]
        int[] head = new int[n + 2];
        for (int v = 1; v <= n; v++) {
            head[v + 1] = head[v] + deg[v];
        }
        int[] pos = new int[n + 2];
        System.arraycopy(head, 0, pos, 0, n + 2);
        int[] kid = new int[Math.max(1, n - 1)];
        for (int i = 2; i <= n; i++) kid[pos[par[i]]++] = i;

        // BFS: parents always land before their children
        int[] order = new int[n];
        int tail = 0;
        order[tail++] = 1;
        for (int h = 0; h < tail; h++) {
            int u = order[h];
            for (int j = head[u]; j < head[u + 1]; j++) {
                order[tail++] = kid[j];
            }
        }

        int[] sz = new int[n + 1];
        for (int v = 1; v <= n; v++) sz[v] = 1;
        for (int i = n - 1; i >= 1; i--) {   // reverse BFS order
            int v = order[i];
            sz[par[v]] += sz[v];             // child is final here
        }

        StringBuilder sb = new StringBuilder(n * 4);
        for (int v = 1; v <= n; v++) {
            sb.append(sz[v] - 1);
            sb.append(v == n ? '\n' : ' ');
        }
        io.print(sb);
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void print(Object o) { sb.append(o); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Walk up from each node | `O(n·depth)` | `O(n)` | ~400 s on a chain, TLE |
| Recursive subtree DP | `O(n)` | `O(n)` stack | StackOverflowError |
| BFS order + reverse scan | `O(n)` | `O(n)` | ~10 ms, AC |

The BFS solution touches every node twice and every edge twice. No
sorting, no hashing, no recursion — the constant factor is tiny.

---

## 7. Gotchas

- **Recursion dies here.** `n = 2·10⁵` on a chain is ~20× the default
  JVM frame budget. Either use the BFS order above, or wrap `main` in
  `new Thread(null, Main::solve, "main", 1 << 26).start()`. Never ship
  a plain recursive `dfs` for a CSES tree problem.
- **Do not assume `par[i] < i`.** The statement never promises the
  boss has a smaller index, so the tempting one-liner
  `for (i = n; i >= 2; i--) sz[par[i]] += sz[i];` is only correct by
  luck. The BFS order makes the dependency explicit and costs `O(n)`.
- **`n = 1` is a real test.** There is no second input line at all and
  `n - 1 = 0` edges, so guard `kid` with `Math.max(1, n - 1)`.
  Expected output is a lone `0`.
- **Output must be one flush.** `2·10⁵` calls to `System.out.println`
  is toolkit trap 2 and alone costs more than the time limit.
- **`int` is enough.** Subtree sizes are bounded by `n = 2·10⁵` — one
  of the few CSES problems where you do not need `long`.

---

## 8. Interview angle

- **The probe is "what order do you evaluate the DP in?"** Saying
  "post-order DFS" is correct but incomplete at this scale. The strong
  answer is "reverse BFS order, or an explicit stack over an Euler
  tour — I am not spending `2·10⁵` JVM frames."
- **The follow-up is "now answer queries."** "Is `u` an ancestor of
  `v`?" upgrades this to an **Euler tour**: record `tin[v]`, `tout[v]`
  in the same pass, then `u` is an ancestor of `v` iff
  `tin[u] ≤ tin[v] && tout[v] ≤ tout[u]` — `O(1)` per query. Files
  `04-1132` and `06-1687` in this folder build on that tour.
- **The second follow-up is "aggregate something else per subtree."**
  Distinct colours, max value, sum of weights — the skeleton is fixed,
  only the merge step changes.
- **Transfers to** LeetCode 1519 (subtree label counts), 508 (most
  frequent subtree sum) and 366 (find leaves) — the same upward fold
  with different accumulators.

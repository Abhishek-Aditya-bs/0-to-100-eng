# 23. Road Construction

> **CSES 1676** · [Task page](https://cses.fi/problemset/task/1676)
> **Difficulty** ★★☆☆☆ · **Pattern** Incremental DSU with size stats
> **LeetCode cousin** Number of Provinces (LC 547) and Redundant
> Connection (LC 684) — same union-find, without the running report
> **Harness** FastIO required

---

## 1. The problem

There are `n` cities and, at the start, no roads at all. Over `m` days
one new road is built per day between two given cities. After each
day, report how many connected components the road network has and how
many cities the largest component contains.

**Input.** First line `n` and `m`. Then `m` lines `a b` — a road is
built between city `a` and city `b`.

**Output.** `m` lines. Line `i` holds two numbers: the component count
and the largest component size after day `i`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n`, always `a ≠ b` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
5 3
1 2
1 3
4 5

Output
4 2
3 3
2 3
```

Day 1 fuses `{1}` and `{2}`, leaving `{1,2} {3} {4} {5}` — 4 groups,
biggest 2. Day 2 pulls `3` in, giving 3 groups, biggest 3. Day 3 joins
`4` and `5`, giving 2 groups; the biggest is still 3.

---

## 2. What is really being asked

**This is incremental connectivity, and nothing else.** Edges are only
ever *added* — never deleted, never re-weighted. That one-directional
property is the exact precondition for disjoint set union. If the
problem ever deleted a road you would need link-cut trees or offline
divide-and-conquer; it does not, so DSU is both sufficient and optimal.

**The two reported numbers are side effects of `union`, not queries.**
A merge lowers the component count by exactly one and creates exactly
one new set. Nothing else on the board changes. So both statistics can
be updated in `O(1)` at the moment of the merge, and the "query" after
each day is just printing two variables.

**The largest size is a running maximum, which is the real trick.**
Merging `{sa}` and `{sb}` produces a set of size `sa + sb`, which is at
least as big as either parent, and leaves every other set untouched.
So the maximum can only grow. You never rescan, and you never need a
multiset of sizes — one `int` suffices.

---

## 3. Brute force

**The honest first idea: recompute from scratch each day.** Keep the
edge list, and after adding day `i`'s road run a BFS over all `n`
cities, labelling components and counting sizes as you go. Take the
count and the max size, print, repeat.

**Cost.** Time `O(m · (n + m))`, space `O(n + m)`.

```
per day   = n + m = 10⁵ + 2·10⁵ = 3·10⁵ ops
m days    = 2·10⁵ × 3·10⁵ = 6 × 10¹⁰ ops
Java does ~10⁸ simple ops/s  ⇒  ~600 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** one full graph sweep is cheap, but doing it two hundred
thousand times costs six hundred seconds against a one second budget.

- `n + m` — the cost of one BFS over the whole network
- `m` — the number of days, i.e. the number of sweeps

**The waste is obvious once named.** Day `i`'s graph differs from day
`i−1`'s by a single edge, yet the sweep throws away everything it
learned. Keeping the component structure between days and patching it
with one merge is the whole optimisation.

---

## 4. Optimal approach

Maintain a forest where each city points at a parent and each root
carries the size of its tree. A road merges the two roots; everything
else is bookkeeping.

```
  start        1   2   3   4   5      comps 5   best 1
               •   •   •   •   •

  road 1-2     1   3   4   5          comps 4   best 2
               │
               2

  road 1-3     1       4   5          comps 3   best 3
              ╱ ╲
             2   3

  road 4-5     1       4              comps 2   best 3
              ╱ ╲      │
             2   3     5
```

**Read it as:** every city is a node in a forest; the root of its tree
is the identity of its component, and each merge hangs the smaller
tree's root under the larger tree's root.

- `comps` — number of trees currently in the forest
- `best` — the largest tree's node count, a running maximum
- `find(x)` — walk parent pointers to the root of `x`'s tree

**Steps.**

1. Initialise `parent[i] = i` and `size[i] = 1` for all `i`; set
   `comps = n` and `best = 1`.
2. For each road `(a, b)`, compute `ra = find(a)` and `rb = find(b)`.
3. If `ra == rb` the cities were already joined — print the unchanged
   pair and move on.
4. Otherwise hang the smaller root under the larger (union by size),
   add the sizes, do `comps--`, and refresh
   `best = max(best, size[newRoot])`.
5. Append the two numbers to the output buffer. Flush once at the end.

**Invariant.** After day `i` is processed, two cities share a root if
and only if the first `i` roads connect them; `comps` counts the roots
and `best` is the largest `size[root]` seen so far.

**Why union by size plus path halving is fast enough.** Union by size
alone keeps every tree's height at `O(log n)`, because a node's depth
only grows when its whole set at least doubles. Path halving — setting
`parent[x] = parent[parent[x]]` while walking up — flattens the trees
as a free side effect of every `find`. Together they give the classic
`O(α(n))` amortised bound, where `α` (alpha) is the inverse Ackermann
function and is `≤ 4` for every input this universe can hold.

**Why `find` is written as a loop.** With union by size the depth is
only `~17` at `n = 10⁵`, so recursion would not actually overflow
here. The loop is still the right habit: it is shorter, has no frame
overhead in the hot path, and removes the question entirely. Toolkit
trap 5 says the same thing for DFS.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int[] parent;
    static int[] size;

    static int find(int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]];   // path halving
            x = parent[x];
        }
        return x;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        parent = new int[n + 1];
        size = new int[n + 1];
        for (int i = 1; i <= n; i++) {
            parent[i] = i;
            size[i] = 1;
        }
        int comps = n, best = 1;
        for (int i = 0; i < m; i++) {
            int a = find(io.nextInt());
            int b = find(io.nextInt());
            if (a != b) {
                if (size[a] < size[b]) {     // smaller under larger
                    int t = a; a = b; b = t;
                }
                parent[b] = a;
                size[a] += size[b];
                comps--;
                if (size[a] > best) best = size[a];
            }
            io.print(comps);
            io.print(' ');
            io.println(best);
        }
        io.flush();
    }

    // ---------- harness, 00-Java-Toolkit.md §3 ----------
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

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| BFS rebuild per day | `O(m(n+m))` | `O(n+m)` | ~600 s — TLE |
| DSU, no union by size | `O(mn)` worst | `O(n)` | chain input — TLE |
| DSU + size + halving | `O((n+m)α)` | `O(n)` | `3·10⁵` — AC |

Memory: two `int[10⁵+1]` arrays is under 1 MB; the output buffer holds
`2·10⁵` short lines, roughly 1.5 MB of `char`.

---

## 7. Gotchas

- **Print a line even when nothing merges.** A road between two cities
  that already share a component changes neither number, but the day
  still happened. Putting the print inside the `if (a != b)` block
  silently emits fewer than `m` lines.
- **`best` starts at `1`, not `0`.** With `n ≥ 1` there is always a
  lone city, so the largest component is at least one before any road
  is built. Starting at `0` gives a wrong first line on the day the
  first road connects nothing new.
- **Union by size is not optional.** Without it, the input
  `1-2, 2-3, 3-4, …` builds a `10⁵`-deep chain and every later `find`
  walks it: `O(mn) = 2·10¹⁰`. The `if (size[a] < size[b]) swap` is
  three lines that decide AC versus TLE.
- **Call `find` before comparing, never compare raw labels.**
  `if (a != b)` on the *input* values is wrong — `1` and `3` differ as
  cities but may already share a root.
- **`2·10⁵` output lines means one `StringBuilder`.** A `println` per
  day is toolkit trap 2 and will not finish in a second.
- **Sizes fit in `int`.** The largest component is at most
  `n = 10⁵`, so no `long` is needed here — a rare case where toolkit
  trap 3 does not bite.

---

## 8. Interview angle

- **The probe is whether you know the max is monotone.** Many
  candidates reach for a `TreeMap<Integer,Integer>` of size counts so
  they can "remove the old sizes and insert the new one". Say out loud
  that a merge can never shrink the maximum, and the whole structure
  collapses to one `int`. That observation is the interview.
- **Expect "what if roads could also be destroyed?"** The honest
  answer: DSU has no undo, so you move to offline divide-and-conquer
  over the timeline with a rollback DSU (union by size only, no path
  compression, so unions can be popped), or to link-cut trees online.
  Naming the constraint that breaks is better than hand-waving a fix.
- **Expect "prove the `α(n)` bound or at least the `log n` one."**
  Union by size doubles a node's set every time its depth increases,
  and a set cannot double more than `log₂ n` times. That argument is
  two sentences and is usually all they want.
- **Transfers to** LC 547, LC 684, LC 721 (Accounts Merge), Kruskal's
  MST, and any "how many groups are left" question — including the
  connected-component checks inside distributed cluster membership
  code, which is where this shows up in backend work.

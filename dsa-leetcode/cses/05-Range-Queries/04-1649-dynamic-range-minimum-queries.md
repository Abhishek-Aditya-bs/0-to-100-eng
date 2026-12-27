# 04. Dynamic Range Minimum Queries

> **CSES 1649** · [Task page](https://cses.fi/problemset/task/1649)
> **Difficulty** ★★★★☆ · **Pattern** Iterative segment tree, RMQ
> **LeetCode cousin** none — pure CP. Range Sum Query – Mutable
> (LC 307) is the sum-flavoured twin of the same structure
> **Harness** FastIO required

---

## 1. The problem

An array of `n` integers and `q` interleaved operations: either **set**
one position to a new value, or report the **minimum** over a range.

**Input.** First line: `n` and `q`. Second line: `x₁ … xₙ`. Then `q`
lines, each either `1 k u` (set `x_k = u`) or `2 a b` (report
`min(xₐ … x_b)`).

**Output.** One line per type-2 query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `xᵢ`, `u` | `1 ≤ xᵢ, u ≤ 10⁹` |
| `k`, `a`, `b` | `1 ≤ k ≤ n`, `1 ≤ a ≤ b ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
8 4
3 2 4 5 1 1 5 3
2 1 4
2 5 6
1 2 3
2 1 4

Output
2
1
3
```

`min(3,2,4,5) = 2`, then `min(1,1) = 1`. The update overwrites `x₂`
from `2` to `3`, so the repeated range is `min(3,3,4,5) = 3` — the old
minimum **increased**, which is the case that breaks every shortcut.

---

## 2. What is really being asked

**This is the crossing point of the two previous problems, and both
of their tricks fail.** The sparse table (problem 02) gives `O(1)`
queries but a single write dirties `O(n log n)` of its cells. The
Fenwick tree (problem 03) handles writes but rests on subtraction, and
minimum has no inverse.

**A "Fenwick tree for minimum" exists and is a trap.** You can make a
BIT answer prefix-minimum if updates only ever *lower* a value, because
then an old node value is simply superseded. The sample's third
operation raises `x₂` from `2` to `3`. Once a value goes up, the nodes
that recorded the old smaller value have no way to recompute — they
would have to rescan their block. Do not go down this road.

**What survives is a tree that stores explicit blocks and recomputes
upward.** Each node holds the minimum of its half of the array; a point
write touches exactly one leaf and then repairs the `log n` ancestors
above it. That is the **segment tree**, and it is the general answer
for any associative combine, invertible or not.

**Write the iterative version.** At `n = q = 2·10⁵` on a 1.00 s limit
shared with C++, the recursive form pays for call frames and risks the
stack (trap 5 in `00-Java-Toolkit.md`). The bottom-up loop is twenty
lines, has no recursion at all, and runs three to four times faster.

---

## 3. Brute force

**The honest first idea.** Keep the plain array. Updates are `O(1)`;
each query scans `a` to `b` tracking a running minimum.

**Cost.** Time `O(n·q)`, space `O(n)`.

```
queries of the form "2 1 n"  = q = 2·10⁵
elements scanned per query   = n = 2·10⁵
total comparisons            = 4·10¹⁰
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the same product as problems 01–03; a mixed workload
of writes and full-range reads pins you at the worst case of both.

**The tempting half-fix** is to cache the global minimum and its
position. It survives updates that lower a value, and dies the moment
the current minimum is raised — you must rescan to find the new one.
The sample contains exactly that operation. It is not an accident.

---

## 4. Optimal approach

**Layout.** Put the `n` leaves at `t[n] … t[2n-1]` and give every
internal node `i` the children `2i` and `2i+1`. Then `t[1]` is the
root and the whole structure is one `int[2n]` — no padding to a power
of two, no node objects, no recursion.

```
                    t[1]=1
             ┌────────┴────────┐
          t[2]=2            t[3]=1
        ┌────┴────┐       ┌────┴────┐
     t[4]=2    t[5]=4  t[6]=1    t[7]=3
     ┌──┴──┐   ┌──┴──┐  ┌──┴──┐   ┌──┴──┐
    t8=3 t9=2 t10=4 t11=5 t12=1 t13=1 t14=5 t15=3
     a0   a1   a2   a3    a4    a5    a6    a7
      3    2    4    5     1     1     5     3
```

**Read it as:** leaf `i` of the array lives at tree index `n + i`, and
every parent holds the minimum of its two children, so `t[1]` is the
minimum of the whole array.

- `t[2i]`, `t[2i+1]` — left and right child of node `i`
- `t[i ^ 1]` — the sibling of node `i`, because XOR with `1` flips
  even to odd and back
- `n = 8` here; the layout needs **no** power-of-two padding, which
  is the main advantage of the bottom-up form

**Query `[l, r)` — climb from both ends and take whole nodes.** Set
`l += n`, `r += n`, then walk upward. If `l` is a **right** child
(`l & 1`), its parent reaches outside the range, so take `t[l]` now
and step past it. If `r` is a right child, then `r-1` is the last node
inside the range, so take `t[r-1]`. Halve both and repeat.

```
query a=1 b=4  ⇒  half-open [l=0, r=4)  ⇒  l=8, r=12

 step  l   r   l odd?  r odd?   taken        res
 ----  --  --  ------  ------   -----------  ---
   1    8  12    no      no     —            ∞
   2    4   6    no      no     —            ∞
   3    2   3    no     yes     t[2] = 2     2
        l=1 r=1  →  l < r fails, stop
                                answer       2
```

**Read it as:** the walk peels off at most two nodes per level and
climbs `log₂ n` levels, so a query visits at most `2 log₂ n ≈ 36`
nodes; here the whole range happened to collapse into the single node
`t[2]`, which covers exactly `a[0..3]`.

- `∞` — `Integer.MAX_VALUE`, the identity element for `min`
- the range is **half-open** on purpose: `r` is one past the end, so
  `l < r` is the natural loop guard and empty ranges cost nothing

**Update — write the leaf, repair the spine.** Set `t[k+n] = u`, then
while the node has a parent, recompute `t[k>>1] = min(t[k], t[k^1])`
and move up. Exactly `log₂ n` writes.

**The steps.**

1. Read the leaves into `t[n … 2n-1]`.
2. For `i = n-1` down to `1`, set `t[i] = min(t[2i], t[2i+1])`.
3. Type 1: overwrite the leaf, then repair ancestors upward.
4. Type 2: convert to half-open and run the two-pointer climb.

**Invariant.** Every internal node `i` equals `min(t[2i], t[2i+1])` at
all times outside the middle of an update, so any node the query takes
is the exact minimum of the leaves beneath it.

**Indexing convention — three of them, so be deliberate.** Input is
**1-indexed inclusive**. The array is **0-indexed**. The query range is
**half-open**. So read `l = a - 1` and `r = b` (not `b - 1`), then add
`n` to both. Getting `r` wrong by one is the single biggest bug source
in this file: `r = b` is correct precisely because `b` was inclusive.

**One caveat worth saying aloud.** When `n` is not a power of two the
leaves wrap around and the tree is not a clean binary tree, so the
query combines nodes in a scrambled order. That is harmless for `min`,
`max`, `gcd` and `+` because they commute. For a **non-commutative**
combine (matrix product, string concatenation) accumulate the left-side
and right-side results separately and join them at the end.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();

        // bottom-up tree: array slot i lives at t[n + i].
        // No power-of-two padding needed in this layout.
        int[] t = new int[2 * n];
        for (int i = 0; i < n; i++) t[n + i] = io.nextInt();
        for (int i = n - 1; i > 0; i--) {
            t[i] = Math.min(t[i << 1], t[i << 1 | 1]);
        }

        while (q-- > 0) {
            if (io.nextInt() == 1) {
                int k = io.nextInt() - 1;   // 1-idx -> 0-idx
                int u = io.nextInt();
                // write the leaf, then repair every ancestor
                for (t[k += n] = u; k > 1; k >>= 1) {
                    t[k >> 1] = Math.min(t[k], t[k ^ 1]);
                }
            } else {
                int l = io.nextInt() - 1;   // inclusive a
                int r = io.nextInt();       // b, already half-open
                int res = Integer.MAX_VALUE;
                for (l += n, r += n; l < r; l >>= 1, r >>= 1) {
                    if ((l & 1) != 0) res = Math.min(res, t[l++]);
                    if ((r & 1) != 0) res = Math.min(res, t[--r]);
                }
                io.println(res);
            }
        }
        io.flush();
    }

    // ---------- harness, from 00-Java-Toolkit.md ----------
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

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Update | Query | Verdict at max n |
|---|---|---|---|
| Plain array rescan | `O(1)` | `O(n)` | **TLE**, ~400 s |
| Sparse table | `O(n log n)` | `O(1)` | **TLE** on updates |
| Fenwick for min | `O(log n)` | `O(log n)` | **Wrong** on raises |
| Iterative seg tree | `O(log n)` | `O(log n)` | **Accepted** |

Build is `O(n)`. Total work `2q log n ≈ 7·10⁶` array touches, in one
`int[4·10⁵]` — 1.6 MB, and contiguous, so it stays cache-friendly.

---

## 7. Gotchas

- **`r = b`, not `b - 1`.** The query loop is half-open. The input
  gives an inclusive `b`, and half-open `r` is one past the end, so
  the two corrections cancel and only `a` gets a `-1`. Writing
  `r = b - 1` silently drops the last element of every range.
- **A Fenwick tree cannot do this.** Prefix-min in a BIT is only
  valid when values never increase. The sample's `1 2 3` raises a
  value, so a BIT answers `2` where the correct answer is `3`.
- **`int[2 * n]`, and `n = 1` still works.** With `n = 1` the single
  leaf sits at `t[1]` and is also the root; the build loop does not
  run and the update loop exits on `k > 1`. Test it — an
  `ArrayIndexOutOfBounds` here means you padded to a power of two
  incorrectly.
- **`Integer.MAX_VALUE` is the identity, not `0`.** Values are
  positive, so seeding `res = 0` makes every answer `0`. If the
  statement ever allows negatives, `Integer.MAX_VALUE` is still
  right and `0` is still wrong.
- **Do not write this recursively.** A recursive `query(node, lo,
  hi, l, r)` is `O(log n)` too but pays call-frame cost on `4·10⁵`
  operations, and it is the shape that blows the stack once `n`
  grows. The iterative form has neither problem.
- **`t[k ^ 1]` is the sibling.** Not `t[k + 1]`. XOR flips the last
  bit in both directions; `+1` is only correct for left children and
  reads a stranger's node for right ones.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you reach for the general
  structure once the shortcut is gone. The chain to say out loud is:
  "no updates and idempotent → sparse table; updates and invertible →
  Fenwick; updates and merely associative → segment tree."
- **The question behind the question.** They want to hear *why* min
  cannot use the Fenwick trick. "Minimum has no inverse, so I cannot
  subtract a prefix, and a BIT for min only tolerates monotone
  decreases" is the answer that ends the topic.
- **The follow-up they ask next.** "Return the *index* of the
  minimum, not the value." Store a packed `long` of
  `(value << 32) | index` and keep using `Math.min` — numeric order
  on the packed value is order by value then by index, exactly the
  packing trick in `00-Java-Toolkit.md` §4.2.
- **The heavier follow-up.** "Now add `u` to every element of a
  range." That needs **lazy propagation**: a second array of pending
  additions pushed down on the way into a node. Problem 06 in this
  folder is the cheap special case where the query is a single point
  and a difference array suffices instead.

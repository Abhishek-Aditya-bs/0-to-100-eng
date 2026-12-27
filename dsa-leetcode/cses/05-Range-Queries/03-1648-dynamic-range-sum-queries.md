# 03. Dynamic Range Sum Queries

> **CSES 1648** · [Task page](https://cses.fi/problemset/task/1648)
> **Difficulty** ★★★☆☆ · **Pattern** Fenwick tree, point update
> **LeetCode cousin** Range Sum Query – Mutable (LC 307) — the same
> operation pair, wrapped in a class
> **Harness** FastIO required

---

## 1. The problem

An array of `n` integers and `q` operations, interleaved. An operation
either **sets** one position to a new value, or asks for the **sum** of
a range. Every query must reflect all updates that came before it.

**Input.** First line: `n` and `q`. Second line: `x₁ … xₙ`. Then `q`
lines, each either `1 k u` (set `x_k = u`) or `2 a b` (report the sum
of `xₐ … x_b`).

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
1 3 1
2 1 4

Output
14
2
11
```

The first query sums `3+2+4+5 = 14`. Then `1 3 1` **overwrites** `x₃`
from `4` to `1` — it does not add `1`. The repeat of the same range now
gives `3+2+1+5 = 11`, exactly `14 - 3`.

---

## 2. What is really being asked

**One word changed from problem 01 and the prefix array is dead.**
Prefix sums are `O(1)` to read and `O(n)` to repair: setting `x₃`
invalidates `pre[3] … pre[n]`. With `q` updates that is `O(n·q)`, the
same `4·10¹⁰` wall as before, now hit from the write side.

**Neither extreme survives** when updates and queries are interleaved
in unknown proportion — you need both at `O(log n)`, which means a
tree over the index range.

**The right tool is the Fenwick tree (binary indexed tree).** It is
the minimal structure for the pair *point update + prefix sum*: one
`long` array of size `n+1`, two four-line loops, no recursion, no node
objects. A segment tree matches it asymptotically at four times the
code and twice the memory traffic.

**Watch the verb.** The statement says *set to `u`*, not *add `u`*.
The Fenwick tree only knows how to add, so you must keep the current
values in a plain `int[]` and feed it the **delta** `u - cur[k]`. This
is the number-one wrong answer on this problem.

---

## 3. Brute force

**The honest first idea.** Keep the array. Updates are `O(1)` — just
write the slot. Queries loop `a` to `b`.

**Cost.** Time `O(1)` per update, `O(n)` per query, so `O(n·q)` worst
case; space `O(n)`.

```
queries of the form "2 1 n"  = q = 2·10⁵
elements touched per query   = n = 2·10⁵
total additions              = 4·10¹⁰
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the killer test is all-queries, no updates —
identical to problem 01's worst case.

**The mirror-image brute force** rebuilds a prefix array after every
update: `O(1)` queries, `O(n)` updates, and an all-updates test
produces the same `4·10¹⁰`. Both extremes lose, which is the signal
that the answer balances the two at `O(log n)`.

---

## 4. Optimal approach

**The Fenwick index layout.** Node `i` stores the sum of a block that
*ends* at `i` and whose length is `lsb(i) = i & -i`, the value of the
lowest set bit of `i`.

```
n = 8.  tree[i] = sum of a[i - lsb(i) + 1 .. i]

  i  bin   lsb  covers     bar over positions 1..8
 --  ----  ---  ---------  ------------------------
  1  0001    1  a[1..1]    #.......
  2  0010    2  a[1..2]    ##......
  3  0011    1  a[3..3]    ..#.....
  4  0100    4  a[1..4]    ####....
  5  0101    1  a[5..5]    ....#...
  6  0110    2  a[5..6]    ....##..
  7  0111    1  a[7..7]    ......#.
  8  1000    8  a[1..8]    ########
```

**Read it as:** the length of the block a node owns equals its lowest
set bit, so nodes at even indices own long blocks and odd indices own
single cells; the eight blocks tile every prefix exactly.

- `lsb(i) = i & -i` — two's complement trick: `-i` is `~i + 1`, so
  `i & -i` isolates the rightmost `1` bit
- the array is **1-indexed and must be**: `lsb(0) = 0`, so index `0`
  makes both loops below spin forever

**Reading a prefix — strip one bit at a time.**

```
prefix(7) :  7 → 6 → 4 → 0          (i -= i & -i)

   7 = 0111   lsb 1   take tree[7] = a[7]        =  5
   6 = 0110   lsb 2   take tree[6] = a[5..6]     =  2
   4 = 0100   lsb 4   take tree[4] = a[1..4]     = 14
   0           stop
                                sum a[1..7]      = 21
```

**Read it as:** each step removes the lowest set bit, so the number of
steps is the number of one-bits in `i`, at most `log₂ n = 18`; the
blocks taken are disjoint and together cover exactly `[1, i]`.

**Writing a point — add one bit at a time.**

```
add(3, delta) :  3 → 4 → 8 → 16 > n, stop   (i += i & -i)

   3 = 0011   +1  → 4        tree[3] += delta
   4 = 0100   +4  → 8        tree[4] += delta
   8 = 1000   +8  → 16       tree[8] += delta
```

**Read it as:** climbing by the lowest set bit visits exactly the
nodes whose block contains position `3`, at most `log₂ n` of them
because each step at least doubles `i`.

**The steps.**

1. Build `tree` in `O(n)`: add each value to `tree[i]`, then push
   `tree[i]` into its parent `i + lsb(i)` when that is `≤ n`.
2. Keep `cur[k]`, the live value at each position.
3. Type 1 `k u`: `add(k, u - cur[k])`, then `cur[k] = u`.
4. Type 2 `a b`: print `prefix(b) - prefix(a-1)`. Subtraction is
   legal because sums are invertible — problem 01's rule, still true.

**Invariant.** At all times `tree[i]` equals the sum of the *current*
values of `a[i - lsb(i) + 1 .. i]`, so `prefix(i)` is exact for every
`i` after every update.

**Indexing convention.** The Fenwick tree is **1-indexed**, `tree[0]`
is unused, and the input is 1-indexed too — so no conversion happens
anywhere. `prefix(0)` returns `0` because the loop body never runs,
which is precisely what `a = 1` needs.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int n;
    static long[] tree;          // 1-indexed, tree[0] unused

    // add delta at position i (1-indexed)
    static void add(int i, long delta) {
        for (; i <= n; i += i & -i) tree[i] += delta;
    }

    // sum of a[1..i]; prefix(0) == 0
    static long prefix(int i) {
        long s = 0;
        for (; i > 0; i -= i & -i) s += tree[i];
        return s;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int q = io.nextInt();

        int[] cur = new int[n + 1];   // live values, 1-indexed
        tree = new long[n + 1];

        // O(n) build: push each node into its parent once
        for (int i = 1; i <= n; i++) {
            cur[i] = io.nextInt();
            tree[i] += cur[i];
            int parent = i + (i & -i);
            if (parent <= n) tree[parent] += tree[i];
        }

        while (q-- > 0) {
            if (io.nextInt() == 1) {
                int k = io.nextInt(), u = io.nextInt();
                add(k, u - cur[k]);   // SET means add a delta
                cur[k] = u;
            } else {
                int a = io.nextInt(), b = io.nextInt();
                io.println(prefix(b) - prefix(a - 1));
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
| Plain array | `O(1)` | `O(n)` | **TLE** on query-heavy |
| Rebuilt prefix sums | `O(n)` | `O(1)` | **TLE** on update-heavy |
| Segment tree | `O(log n)` | `O(log n)` | Accepted, 4× the code |
| Fenwick tree | `O(log n)` | `O(log n)` | **Accepted** |

Total work: `q log n = 2·10⁵ × 18 ≈ 3.6·10⁶` array touches. Space is
one `long[n+1]` plus one `int[n+1]` — about 2.4 MB.

---

## 7. Gotchas

- **"Update to `u`" is assignment, not increment.** `add(k, u)` is
  wrong. You need `add(k, u - cur[k])` and a `cur[]` array to hold
  the live values. On the sample this is the difference between `11`
  and `15`, so it fails on the provided test — check there first.
- **`tree` must be `long`.** `tree[n]`-style nodes hold up to
  `2·10⁵ × 10⁹ = 2·10¹⁴`. An `int` array wraps silently. Trap 3.
- **The Fenwick tree is 1-indexed, non-negotiably.** `lsb(0) = 0`,
  so `i -= i & -i` from `i = 0` never moves and `i += i & -i` never
  grows. A 0-indexed Fenwick hangs, it does not merely mis-answer.
- **Let `delta` widen to `long`.** `u - cur[k]` fits in an `int`,
  but the signature `add(int, long)` promotes it so the accumulation
  inside `add` is 64-bit.
- **`prefix(a - 1)` with `a = 1` calls `prefix(0)`.** That must
  return `0`, and it does — the guard `i > 0` fails immediately. Do
  not add a special case for it.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you can state the
  operation pair before naming a structure. "Point update, range sum,
  interleaved, `n = 2·10⁵` → Fenwick tree, `O(log n)` both" is a
  complete answer in one breath.
- **Why they like it.** Explaining `i & -i` is a real test of
  two's-complement fluency, and the update and query loops walking in
  *opposite* bit directions is an idea you either understand or have
  merely memorised.
- **The follow-up they ask next.** "Now updates apply to a range."
  Range update with point query is a Fenwick over a difference array
  — problem 06 of this folder. Range update *and* range query needs
  two Fenwick trees, or a lazy segment tree.
- **The sharp follow-up.** "Find the smallest `i` with
  `prefix(i) ≥ target`." Do not binary-search over `prefix`, which is
  `O(log² n)`. Descend the Fenwick tree by bits from `1 << log[n]`
  downwards for `O(log n)`. Knowing that trick exists marks you as
  someone who has used the structure, not just read about it.
- **Where the pattern transfers.** LC 307 is this problem verbatim;
  LC 315 (Count of Smaller Numbers After Self) and LC 493 (Reverse
  Pairs) are both "Fenwick over compressed values, sweep right to
  left" — the single most reusable BIT pattern in interviews.

# 06. Range Update Queries

> **CSES 1651** · [Task page](https://cses.fi/problemset/task/1651)
> **Difficulty** ★★★☆☆ · **Pattern** Difference array over a Fenwick
> **LeetCode cousin** Corporate Flight Bookings (LC 1109) — the
> offline difference-array half of this problem
> **Harness** FastIO required

---

## 1. The problem

An array of `n` integers and `q` interleaved operations. An operation
either **adds** a value `u` to every element of a range, or asks for
the **current value of a single position**.

**Input.** First line: `n` and `q`. Second line: `x₁ … xₙ`. Then `q`
lines, each either `1 a b u` (add `u` to `xₐ … x_b`) or `2 k` (report
`x_k`).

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
8 3
3 2 4 5 1 1 5 3
2 4
1 2 5 1
2 4

Output
5
6
```

Position `4` starts at `5`. Then `1 2 5 1` adds `1` to positions
`2…5`, which includes position `4`, so the second read returns `6`.
Note the update is an **increment**, not an assignment — the opposite
verb from problems 03 and 04.

---

## 2. What is really being asked

**This is problem 03 turned inside out.** There the update was a point
and the query a range; here the update is a range and the query a
point. That duality is not a coincidence, and the fix is to make the
program see the *old* problem again.

**The move is to stop storing the array and store its differences.**
Define `d[i] = xᵢ - xᵢ₋₁` with `x₀ = 0`. Then the value at position
`k` is the prefix sum `d[1] + … + d[k]`, and adding `u` to a whole
range touches only **two** cells of `d`. Range update becomes a point
update; point query becomes a prefix sum. Word for word, problem 03.

**Which means the structure is the same Fenwick tree,** just laid over
`d` instead of over `x`. Two `O(log n)` operations, one `long[]`, the
same fifteen lines you already wrote.

**Why not lazy propagation?** A lazy segment tree solves this too, and
you would need it if the query were a *range* rather than a point. It
is the right name to know, and the wrong tool to reach for here: forty
extra lines to buy generality the statement never asks for.

---

## 3. Brute force

**The honest first idea.** Keep the array. A type-2 query is `O(1)`.
A type-1 update loops `a` to `b` and adds `u` to each cell.

**Cost.** Time `O(1)` per query, `O(n)` per update, so `O(n·q)`
overall; space `O(n)`.

```
updates of the form "1 1 n u" = q = 2·10⁵
cells touched per update      = n = 2·10⁵
total additions               = 4·10¹⁰
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the killer test is all-updates spanning the whole
array — the mirror image of problem 03's all-queries test, and the
same `4·10¹⁰`.

**The offline shortcut does not apply.** If every update came before
every query you could use a plain difference array and one final
prefix pass, `O(n + q)`, which is LC 1109. CSES interleaves them, so
you must be able to read a prefix at any moment, and that is what
forces a Fenwick tree instead of a flat array.

---

## 4. Optimal approach

**Step one: change coordinates to differences.**

```
i     :   1    2    3    4    5    6    7    8
x     :   3    2    4    5    1    1    5    3
d     :   3   -1    2    1   -4    0    4   -2
          └─  d[i] = x[i] - x[i-1],  with x[0] = 0

prefix of d up to 4  =  3 + (-1) + 2 + 1  =  5  =  x[4]
```

**Read it as:** `d` is the list of jumps between neighbours, so
replaying the jumps from the left rebuilds any element — the value at
`k` is exactly the prefix sum of `d` up to `k`.

- `x₀ = 0` — the implicit left sentinel, which makes `d[1] = x₁`
- the map is a bijection: `x` and `d` carry the same information

**Step two: see why a range add is two point writes.** Adding `u` to
`d[a]` lifts every prefix from `a` rightwards by `u`. Adding `-u` to
`d[b+1]` cancels that lift from `b+1` rightwards. What is left is a
rectangle over exactly `[a, b]`.

```
 d[a] += u        ┌──────────────────────────────
             ─────┘
                  a

 d[b+1] -= u      ──────────────────┐
                                    └─────────────
                                   b+1

 net on x[i]      ┌──────────────────┐
             ─────┘                  └─────────────
                  a                  b
```

**Read it as:** a step up at `a` and a matching step down just past
`b` compose into a single plateau covering the range, so one range
update costs two `O(log n)` Fenwick writes instead of `b - a + 1`.

- `b+1` may equal `n+1`, which is why the tree is sized for `n+1`
  logical positions — see Gotchas

**A trace of the sample's update `1 2 5 1`.**

```
 i    :   1    2    3    4    5    6    7    8
 d    :   3   -1    2    1   -4    0    4   -2
 delta:       +1                  -1
 d'   :   3    0    2    1   -4   -1    4   -2

 prefix to 4 = 3 + 0 + 2 + 1 = 6      ⇒ x[4] = 6  ✓
 prefix to 6 = 3+0+2+1-4-1   = 1      ⇒ x[6] = 1  (untouched)
```

**The steps.**

1. Size a Fenwick tree for `n+1` logical positions, so the array is
   `long[n+2]`.
2. Reading the input, insert `d[i] = xᵢ - xᵢ₋₁` at position `i`.
3. Type 1 `a b u`: `add(a, u)` and `add(b+1, -u)`.
4. Type 2 `k`: print `prefix(k)`.

**Invariant.** The Fenwick tree always represents the current
difference array `d`, so `prefix(k)` equals the current `x_k` after
every update that has been applied so far.

**Indexing convention.** Everything here is **1-indexed** — input,
`d`, and the Fenwick tree — so no `-1` appears anywhere. The one index
that does not come from the input is `b+1`, which ranges up to `n+1`
and is the reason the array needs one extra slot.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int m;                // logical size = n + 1
    static long[] tree;          // Fenwick over the diff array

    static void add(int i, long v) {
        for (; i <= m; i += i & -i) tree[i] += v;
    }

    // prefix(k) = d[1] + ... + d[k] = current value at k
    static long prefix(int i) {
        long s = 0;
        for (; i > 0; i -= i & -i) s += tree[i];
        return s;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();

        m = n + 1;               // position b+1 can reach n+1
        tree = new long[m + 1];

        int prev = 0;            // x[0] = 0 sentinel
        for (int i = 1; i <= n; i++) {
            int x = io.nextInt();
            add(i, x - prev);    // insert d[i] = x[i] - x[i-1]
            prev = x;
        }

        while (q-- > 0) {
            if (io.nextInt() == 1) {
                int a = io.nextInt(), b = io.nextInt();
                long u = io.nextInt();
                add(a, u);       // step up at a
                add(b + 1, -u);  // step down just past b
            } else {
                io.println(prefix(io.nextInt()));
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
| Plain array | `O(n)` | `O(1)` | **TLE** on wide updates |
| Flat diff array | `O(1)` | `O(n)` | **TLE** on many queries |
| Lazy segment tree | `O(log n)` | `O(log n)` | Accepted, over-built |
| Fenwick over `d` | `O(log n)` | `O(log n)` | **Accepted** |

Build is `O(n log n)` from `n` calls to `add`; total work is about
`(n + 2q) log n ≈ 1.1·10⁷` array touches.

---

## 7. Gotchas

- **Size the tree for `n+1`, not `n`.** The update `1 1 n u` writes
  at `b+1 = n+1`. With a `long[n+1]` array that is an
  `ArrayIndexOutOfBounds`; with a loop bound of `n` the `-u` is
  silently dropped and every later query on the tail is too large.
- **`long`, everywhere.** Start at `10⁹` and apply `2·10⁵` updates of
  `10⁹` each: a single position can reach `2·10¹⁴`. Both the tree and
  the `u` variable must be 64-bit. Trap 3.
- **The update is `+u`, not `= u`.** Opposite of problems 03 and 04,
  which is exactly why this one needs no `cur[]` array. Read the verb
  in the statement every time; CSES varies it deliberately.
- **`prefix(k)` is the answer, not `prefix(k) - prefix(k-1)`.** The
  tree holds differences, so a single prefix already *is* the value.
  Subtracting again returns `d[k]`, the jump, which is wrong and
  often looks plausible on small tests.
- **Do not rebuild `d` from a stored `x`.** There is no `x` array in
  this solution and there should not be — the difference array is the
  only representation. Keeping both invites them to disagree.
- **Everything is 1-indexed.** No `-1` anywhere. If you find yourself
  writing `a - 1`, you have imported a convention from problem 02 or
  04 that does not belong here.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you recognise the duality.
  "Range update with point query is the transpose of point update
  with range query, and a difference array is the transpose map" is
  the sentence that shows you understand the structure rather than
  the recipe.
- **The follow-up they ask next.** "Now I want range update *and*
  range sum." Two Fenwick trees, `B1` and `B2`. For a range add of
  `v` on `[l, r]`: add `v` at `l` and `-v` at `r+1` in `B1`; add
  `v·(l-1)` at `l` and `-v·r` at `r+1` in `B2`. Then
  `prefixSum(i) = B1.prefix(i)·i - B2.prefix(i)`. The alternative
  is a **lazy-propagation segment tree**, which generalises to
  range-assign and range-min as well.
- **The 2D follow-up.** "Add to a sub-rectangle, read one cell." The
  same trick with four corner writes on a **2D Fenwick tree**:
  `+u` at `(r₁,c₁)`, `-u` at `(r₁,c₂+1)` and `(r₂+1,c₁)`, `+u` at
  `(r₂+1,c₂+1)`. Inclusion–exclusion, same as problem 07.
- **Where the pattern transfers.** LC 1109 (Corporate Flight
  Bookings) and LC 370 (Range Addition) are the offline version — no
  tree needed, one flat difference array and a final prefix pass.
  Spotting that all updates precede all queries is worth an order of
  magnitude, so always ask whether the problem is offline.

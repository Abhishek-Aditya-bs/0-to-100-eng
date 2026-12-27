# 19. Josephus Problem II

> **CSES 2163** · [Task page](https://cses.fi/problemset/task/2163)
> **Difficulty** ★★★★☆ · **Pattern** Fenwick tree as order statistic
> **LeetCode cousin** Find the Winner of the Circular Game — LC 1823
> **Harness** FastIO required (2·10⁵ numbers of output)

## 1. The problem

Children `1 … n` stand in a circle. Repeatedly, `k` children are
skipped and the next one is removed, continuing from just after the
removed child, until the circle is empty. Print the removal order.

**Input.** One line with two integers `n` and `k`.

**Output.** `n` integers: the removal order.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `k` | `0 ≤ k ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
7 2

Output:
3 6 2 7 5 1 4
```

Skip `1, 2`, remove `3`. Skip `4, 5`, remove `6`. Skip `7, 1`, remove
`2`. And so on. Note `k = 2` here means *two skipped*, so it is
every **third** child — not the same convention as problem 18.

## 2. What is really being asked

**Problem 18 with `k = 1` in this convention — and that one extra
degree of freedom breaks the queue.** Rotating a queue `k` times per
removal costs `O(nk)`, and `k` reaches `10⁹`. The circle must be
indexed, not walked.

**Take the modulo once instead of rotating.** If `m` children remain
and counting starts at 0-based position `cur` among them, the child
removed is the one at position `(cur + k) mod m`. One arithmetic
operation replaces `k` steps of walking. The circle is gone; what
remains is an **ordered list with two operations**: "give me the
`i`-th element" and "delete an element".

**That pair is exactly what a Fenwick tree over the alive flags
gives you.** Store `1` at every position, `0` once removed. Then
`prefix(i)` counts the alive children in `1…i`, and the `i`-th alive
child is found by descending the tree — `O(log n)` per removal.
"Select the i-th surviving element" is the order-statistic query, and
recognising it here is the whole problem.

## 3. Brute force

**The honest first idea.** Reuse the queue from problem 18: rotate the
front to the back `k` times, then pop and print.

**Cost.** Time `O(n·k)`, space `O(n)`.

```
n = 2·10⁵, k = 10⁹  ⇒  n · k = 2·10¹⁴ rotations
Java does ~10⁸ simple ops/s  ⇒  ~23 days  ⇒  TLE (limit 1.00 s)
```

Modding `k` by the current size first kills the `10⁹` — rotations drop
to `O(n · m) = O(n²)` — but that is still `2·10¹⁰`.

**The right idea in the wrong container.** Keep an `ArrayList`,
compute `idx = (cur + k) % m`, call `remove(idx)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ element moves in arraycopy
even at ~10⁹ moves/s  ⇒  ~20 s  ⇒  TLE
```

The index arithmetic is already correct and final. Only the container
is wrong: `ArrayList` answers "the `i`-th element" in `O(1)` but pays
`O(m)` to delete. We need both in `O(log n)`.

## 4. Optimal approach

Keep a Fenwick tree `bit` over positions `1…n` holding `1` for alive
and `0` for removed. Find the `(idx+1)`-th alive by walking down the
tree from the largest power of two, greedily taking a jump whenever
the count it covers is still short of the target.

```
n = 7, all alive.  Find the 5th alive child.

  pw = 4:  bit[4] = 4  (covers 1..4)   4 < 5 ✓ take
           p = 4,  target 5 − 4 = 1
  pw = 2:  bit[6] = 2  (covers 5..6)   2 < 1 ✗ skip
  pw = 1:  bit[5] = 1  (covers 5..5)   1 < 1 ✗ skip
  answer = p + 1 = 5
```

**Read it as:** `p` is the largest position whose prefix count is
still below the target, so `p + 1` is the position where the count
first reaches it — the `t`-th alive child.

- `pw` — the jump size, halving each step: `4, 2, 1`
- `bit[p + pw]` — the count of alive children in `(p, p+pw]`

The bookkeeping between removals:

```
idx = (cur + k) mod m          m = children still alive
child = the (idx + 1)-th alive
m   = m − 1
cur = idx mod m                (0 when m becomes 0)
```

**Read it as:** the removed child sat at 0-based rank `idx`, so after
the deletion the child who followed them now sits at that same rank —
which is where the next count starts.

- `idx` — 0-based rank among the survivors, not a child number
- the final `mod m` handles removal of the last element, where
  counting wraps to the front

**The steps.**

1. Build the Fenwick tree with every position alive in `O(n)`:
   `bit[i] = i & -i`, since that node covers exactly `i & -i` ones.
2. Set `m = n`, `cur = 0`.
3. While `m > 0`: compute `idx`, descend to find the child, subtract
   `1` at that position, decrement `m`, update `cur`, append the
   child number to the output buffer.
4. Print the buffer as one space-separated line.

**Invariant.** `prefix(i)` always equals the number of children in
`1…i` who have not yet been removed, so the descent always returns a
child who is genuinely still in the circle.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int n;
    static int[] bit;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        long k = io.nextInt();     // long: cur + k can reach 10^9

        bit = new int[n + 1];
        for (int i = 1; i <= n; i++) bit[i] = i & -i;  // all alive
        int log = Integer.highestOneBit(n);

        StringBuilder out = new StringBuilder();
        int m = n, cur = 0;
        while (m > 0) {
            int idx = (int) ((cur + k) % m);   // 0-based rank
            int child = kth(idx + 1, log);
            add(child, -1);                    // mark removed
            m--;
            cur = (m == 0) ? 0 : idx % m;
            out.append(child);
            out.append(m == 0 ? '\n' : ' ');
        }

        io.print(out);
        io.flush();
    }

    static void add(int i, int v) {
        for (; i <= n; i += i & -i) bit[i] += v;
    }

    // position of the t-th alive child, t >= 1
    static int kth(int t, int log) {
        int p = 0;
        for (int pw = log; pw > 0; pw >>= 1) {
            if (p + pw <= n && bit[p + pw] < t) {
                p += pw;
                t -= bit[p];
            }
        }
        return p + 1;
    }

    // ---------- reusable harness ----------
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }

        void print(Object o) { sb.append(o); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Queue, rotate k times | `O(nk)` | `O(n)` | ~23 days, TLE |
| ArrayList remove(idx) | `O(n²)` | `O(n)` | ~20 s, TLE |
| Fenwick find-kth | `O(n log n)` | `O(n)` | ~35 ms |

## 7. Gotchas

- **`cur + k` can exceed `int`.** `k ≤ 10⁹` and `cur < 2·10⁵`, which
  still fits — but only by a factor of two, and one careless
  `cur + 2*k` wraps. Declare `k` as `long` and the class of bug is
  gone (toolkit trap 3).
- **`k = 0` is legal and means "remove the current child".** The
  formula handles it: `idx = cur % m`. Test `n = 7, k = 0`, which must
  print `1 2 3 4 5 6 7`. A solution that assumes `k ≥ 1` divides by
  zero or skips one child too many.
- **`cur = idx % m` after decrementing `m`, not before.** When the
  removed child was last in index order, counting wraps to the front
  and `cur` must become `0`. Using the old `m` leaves `cur = m-1` and
  breaks only some inputs — the worst kind of bug.
- **The descent compares `bit[p + pw] < t`, strictly.** With `<=` you
  land one position past the answer whenever the prefix count hits
  `t` exactly. Check it against the `n = 7` trace in §4.
- **The convention is `k` skipped, one removed.** Problem 18 removes
  every second child, which is `k = 1` in this problem's language,
  not `k = 2`. Re-read the sample on any Josephus variant.

## 8. Interview angle

- **What is probed:** can you name the data structure from the
  operations? "Find the `i`-th surviving element and delete it" is an
  order-statistic query. The candidates who get there say the words
  "order statistic"; the ones who do not reach for a linked list and
  stall.
- **The follow-up:** "do it without a Fenwick tree." A segment tree
  over counts with the same descent, or a balanced BST with subtree
  sizes. In C++ people reach for the policy-based `order_of_key`
  tree; in Java there is no such thing in the standard library, which
  is exactly why the Fenwick descent is worth memorising.
- **The second follow-up:** "just the survivor, `n = 10¹⁸`." Then
  simulation is impossible and you need the recurrence
  `J(1) = 0`, `J(m) = (J(m-1) + k + 1) mod m` — `O(n)` — and for the
  huge-`n` case the block-jumping refinement of it.
- **Transfers to:** LC 315 (Count of Smaller Numbers After Self) and
  LC 493 (Reverse Pairs), which use the same Fenwick tree for rank
  queries, and LC 1823 for the Josephus recurrence itself.

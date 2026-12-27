# 01. Static Range Sum Queries

> **CSES 1646** · [Task page](https://cses.fi/problemset/task/1646)
> **Difficulty** ★☆☆☆☆ · **Pattern** Prefix sums over a static array
> **LeetCode cousin** Range Sum Query – Immutable (LC 303) — the
> same problem with a class wrapper instead of stdin
> **Harness** FastIO required

---

## 1. The problem

You are given an array of `n` integers and then `q` questions. Each
question names a range `[a, b]` and asks for the sum of the array
values inside it. The array never changes between questions.

**Input.** First line: `n` and `q`. Second line: `n` integers
`x₁ … xₙ`. Then `q` lines, each holding two integers `a` and `b`.

**Output.** One line per query: the sum of `xₐ … x_b`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` (1-indexed, inclusive) |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
8 4
3 2 4 5 1 1 5 3
2 4
5 6
1 8
3 3

Output
11
2
24
4
```

Query `2 4` covers `x₂, x₃, x₄ = 2, 4, 5`, which sums to `11`. Query
`3 3` is the single element `x₃ = 4` — ranges are inclusive on both
ends, so a one-element range is legal and common in the tests.

---

## 2. What is really being asked

**The word "static" is the entire problem.** No update ever arrives.
That one fact collapses the answer from a data structure to an array:
you precompute every prefix once and every query becomes a single
subtraction. If the statement had allowed updates you would need a
Fenwick tree; it does not, so you do not.

**Sums are invertible, and that is why prefixes work.** The sum over
`[a, b]` equals the sum over `[1, b]` minus the sum over `[1, a-1]`.
That subtraction is only legal because addition has an inverse. Keep
that sentence — it is the line that decides, three problems from now,
why the same trick works for XOR and fails for minimum.

**This is the entry point to the whole Range Queries section.** Every
later problem is this one plus a missing property. Hold this table in
your head; it is the map:

| Update | Query | Structure | Cost |
|---|---|---|---|
| none | sum | prefix sums | `O(1)` |
| none | min / max | sparse table | `O(1)` |
| point | sum | Fenwick (BIT) | `O(log n)` |
| point | min | segment tree | `O(log n)` |
| range | point | diff array + BIT | `O(log n)` |
| range | range | lazy segment tree | `O(log n)` |

Two more rows you will meet later and should recognise by name: a
**merge-sort tree** for "how many values in `[a,b]` are `< k`", and a
**persistent segment tree** for "the array as it looked at time `t`".
When neither fits and the queries are offline, **Mo's algorithm** at
`O((n + q)√n)` is the fallback.

---

## 3. Brute force

**The honest first idea.** For each query, walk from `a` to `b` and
add. Ten seconds of typing, no precomputation, no indexing subtlety.

**Cost.** Time `O(n·q)`, space `O(n)`.

```
worst range length  = n          = 2·10⁵
queries             = q          = 2·10⁵
total additions     = n · q      = 4·10¹⁰
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s   ⇒  TLE (limit 1.00 s)
```

**Read it as:** the adversarial test is `q` copies of the query
`1 n`, which makes every query cost a full array scan, so the work is
the product of the two bounds and lands four hundred times over the
limit.

- `4·10¹⁰` — not a borderline number, it is off by 2.5 orders of
  magnitude; no constant-factor tuning rescues it

**A second, quieter TLE** hides here even with the right algorithm:
`4·10⁵` reads with `Scanner` and `2·10⁵` calls to `println`. Traps 1
and 2 from `00-Java-Toolkit.md`, fatal on their own at this size.

---

## 4. Optimal approach

Build one extra array `pre` where `pre[i]` is the sum of the first `i`
elements. Then every query is one subtraction.

```
index :   0    1    2    3    4    5    6    7    8
x     :   -    3    2    4    5    1    1    5    3
pre   :   0    3    5    9   14   15   16   21   24
                    ^              ^
                 pre[1]          pre[4]
                    └──────────────┘
          sum(2..4) = pre[4] - pre[1] = 14 - 3 = 11
```

**Read it as:** `pre` is shifted one slot right of `x` so that
`pre[0] = 0` can stand for the empty prefix; the sum of the window
`[a, b]` is the long prefix minus the short prefix.

- `pre[0] = 0` — the sentinel that makes `a = 1` need no special case
- `pre[i]` — sum of `x₁ … xᵢ`, inclusive, 1-indexed

**The steps.**

1. Allocate `long[] pre = new long[n + 1]`. `long`, not `int` — see
   the arithmetic in Gotchas.
2. For `i` from `1` to `n`, set `pre[i] = pre[i-1] + xᵢ`. You never
   need to store `x` itself.
3. For each query `(a, b)`, print `pre[b] - pre[a-1]`.
4. Buffer all output in one `StringBuilder` and flush once.

**Invariant.** After step `i` of the build loop, `pre[j]` holds the
exact sum of `x₁ … x_j` for every `j ≤ i`, and nothing later in the
program ever writes to `pre` again.

**Indexing convention.** Both the input and `pre` are **1-indexed**,
and `pre[0]` is the empty-prefix sentinel. Keeping the array 1-indexed
means the formula `pre[b] - pre[a-1]` uses the query's numbers exactly
as read — no `-1` sprinkled at the call site. That is the whole reason
to burn one array slot.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();

        // 1-indexed: pre[0] = 0 is the empty prefix,
        // pre[i] = x1 + ... + xi. The raw array is not kept.
        long[] pre = new long[n + 1];
        for (int i = 1; i <= n; i++) {
            pre[i] = pre[i - 1] + io.nextInt();  // long accum
        }

        while (q-- > 0) {
            int a = io.nextInt(), b = io.nextInt();
            io.println(pre[b] - pre[a - 1]);     // a,b 1-indexed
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Rescan per query | `O(n·q)` | `O(n)` | **TLE**, ~400 s |
| Prefix sums, `int` | `O(n + q)` | `O(n)` | **Wrong answer** |
| Prefix sums, `long` | `O(n + q)` | `O(n)` | **Accepted**, easily |
| Fenwick tree | `O((n+q) log n)` | `O(n)` | Passes, pointless |

---

## 7. Gotchas

- **`long` is mandatory for the prefix array.** The total is
  `n · max(xᵢ) = 2·10⁵ × 10⁹ = 2·10¹⁴`, which is about `10⁵` times
  past `Integer.MAX_VALUE`. With `int` the build loop wraps silently
  and you fail on a large test with no clue why. Trap 3.
- **`pre[a - 1]`, never `pre[a]`.** Off by one here is the most
  common wrong answer on this problem. Sanity-check `a = b = 3` on
  the sample: `pre[3] - pre[2] = 9 - 5 = 4`. If you get `5`, you
  subtracted the wrong prefix.
- **Allocate `n + 1` slots, not `n`,** because `pre[0]` exists. An
  `ArrayIndexOutOfBounds` on the query `1 n` is the symptom.
- **`io.flush()` at the end.** Everything accumulates in one
  `StringBuilder`; forget the flush and you print nothing and score
  zero on a solution that is otherwise perfect.
- **Do not reach for a Fenwick tree.** It is correct, it costs a
  `log n` factor and forty more lines, and an interviewer will read
  it as "did not notice the array is static".

---

## 8. Interview angle

- **What the interviewer probes.** Whether you notice and say the
  word "immutable" before writing code. The signal they want is that
  you match the structure to the *operation mix*, not to the topic
  label on the question.
- **The follow-up they ask next.** "Now values can change." That is
  CSES 1648 in this same folder: point update plus range sum, which
  is exactly a Fenwick tree. Say the name, state `O(log n)`, and
  explain that prefix sums die because one update invalidates `O(n)`
  prefixes.
- **Where the pattern transfers.** LC 303 is this problem verbatim,
  LC 560 (Subarray Sum Equals K) is prefix sums plus a hash map, and
  LC 1314 (Matrix Block Sum) is the 2D version — CSES 1652, problem
  07 of this folder. Once you hear "range aggregate over a fixed
  array", prefix sums are the first words out of your mouth.

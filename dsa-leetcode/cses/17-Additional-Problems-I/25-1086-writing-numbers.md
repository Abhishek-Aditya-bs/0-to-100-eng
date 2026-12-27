# 25. Writing Numbers

> **CSES 1086** · [Task page](https://cses.fi/problemset/task/1086)
> **Difficulty** ★★★☆☆ · **Pattern** Binary search on answer + digit count
> **LeetCode cousin** Number of Digit One (233)
> **Harness** BufferedReader is fine

---

## 1. The problem

You type the list `1, 2, 3, …` on a keyboard. Each of the ten keys
`0`–`9` may be pressed **at most `n` times in total** across the whole
session. Print the **last number you can finish writing**.

**Input** — one line: the integer `n`.

**Output** — one integer: the last number you can write.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10¹⁸` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input                Output
5                    12
```

Writing `1 … 12` presses key `1` in `1`, `10`, `11` (twice) and `12` —
exactly five times. Writing `13` would need a sixth `1`, which the
budget forbids, so `12` is the last number.

---

## 2. What is really being asked

**Classification first.** There is no clever data structure here. This
is **binary search on the answer**, the technique from
[02 — Sorting and Searching](../02-Sorting-and-Searching/)
(*Factory Machines*, *Array Division*), bolted onto a **closed-form
digit-counting formula**, which is
[07 — Mathematics](../07-Mathematics/) territory. The keyboard story is
a costume. Strip it and you get:

> find the largest `m` such that no digit occurs more than `n` times in
> the concatenation `1 2 3 … m`.

**Why binary search is legal.** Let `f(d, m)` be the number of times
digit `d` appears while writing `1 … m`. Every `f(d, ·)` is
non-decreasing in `m` — writing one more number never un-presses a key.
So the predicate `P(m) = "every digit fits in n presses"` is **monotone
false-after-true**: once some digit overflows, it stays overflowed.
That is exactly the shape binary search needs.

**One digit rules them all.** You do not have to test ten digits.
For every `m ≥ 1`, digit `1` is pressed at least as often as any other
digit — proof in §4. So `P(m) ⇔ f(1, m) ≤ n`, and the whole problem
collapses to "binary search the largest `m` with `f(1, m) ≤ n`".

---

## 3. Brute force

The honest first idea: simulate. Keep `long[] used = new long[10]`,
walk `m = 1, 2, 3, …`, split each `m` into digits, bump the counters,
and stop the moment some counter passes `n`.

**Cost.** Time `O(answer · log₁₀ answer)`, space `O(1)`.

The arithmetic that kills it — the answer for the largest input:

```
n        = 10¹⁸
answer  ≈ 5.2 × 10¹⁷        (see the run below)
Java     ~ 10⁸ simple ops/s
runtime ≈ 5 × 10⁹ seconds  ⇒  ~160 years   (limit 1.00 s)
```

**Read it as:** the answer itself is astronomically larger than any
loop you are allowed to run, so *counting one number at a time is
hopeless by a factor of 10¹⁰*. You need `f(1, m)` in closed form and a
`O(log)` search on top.

---

## 4. Optimal approach

### 4.1 Counting one digit in one column

Fix a power of ten `p` (the column: ones, tens, hundreds, …) and split
`m` at that column:

```
        m = 1 3 4 7 2        p = 100
            ─────┬─────
       high = 13 │ cur = 4 │ low = 72
```

**Read it as:** `high = m / (10p)` is everything left of the column,
`cur = (m / p) % 10` is the digit in the column, and `low = m % p` is
everything to the right.

How many numbers in `1 … m` carry digit `d` in *this* column? The
column holds `d` for a full block of `p` consecutive numbers, once per
`high` value:

```
count(d, p) = high · p
            + p          if cur > d      (the block is complete)
            + low + 1    if cur == d     (the block is cut short)
            + 0          if cur < d
```

**Read it as:** every one of the `high` completed cycles contributes a
whole block of `p` numbers; the partial cycle at the top contributes a
whole block if the current digit is past `d`, a truncated block if it
sits exactly on `d`, and nothing if it has not reached `d` yet.

- `high · p` — completed cycles below the current one
- `low + 1` — the `+1` counts `m` itself

Sum over all columns `p = 1, 10, 100, …` and you have `f(d, m)` in
`O(log₁₀ m)` — about 19 iterations at the maximum input.

### 4.2 Why digit 1 is always the worst

Look at the column formula as a function of `d` with `high, cur, low`
fixed. The term `high · p` does not depend on `d` at all, and the
correction term is `p`, then `low + 1`, then `0` as `d` climbs past
`cur`. So the per-column count is **non-increasing in `d`** for
`d ≥ 1`. Summing columns preserves that. Hence

```
f(1, m) ≥ f(2, m) ≥ … ≥ f(9, m)
```

and digit `0` loses too, because leading zeros are never typed — its
formula is the same one with `high` replaced by `high − 1`.

A 10-second sanity check on the small cases, which is what makes the
claim feel inevitable rather than asserted:

```
m = 1..9    each digit once          ⇒ 1 ties with all
m = 1..10   '1' twice (1, 10)        ⇒ 1 pulls ahead
m = 1..12   '1' five times           ⇒ 1 is far ahead
```

Every new decade `10, 11, …, 19` pours ten extra `1`s in before any
other digit gets its turn. Digit `1` never gives that lead back.

### 4.3 The search

```
lo = 1, hi = 2·10¹⁸
while lo ≤ hi:
    mid = lo + (hi − lo)/2
    if f(1, mid) ≤ n:  ans = mid; lo = mid + 1
    else:              hi = mid − 1
```

**Invariant.** Every `m ≤ ans` is writable and every `m > hi` is not;
the window `[lo, hi]` always contains the boundary between them.

**Why `hi = 2·10¹⁸` is safe.** Each of the 18 lower columns of a number
near `2·10¹⁸` contributes about `2·10¹⁷` presses of `1`, so
`f(1, 2·10¹⁸) ≈ 3.6·10¹⁸`, comfortably past the largest possible
`n = 10¹⁸`. The true answer for `n = 10¹⁸` is `524638270000000000`,
well inside the window.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    // any count above this already exceeds n: clamp, stay in range
    static final long CAP = 4_000_000_000_000_000_000L;

    // how many times digit '1' is pressed writing 1,2,...,m
    static long ones(long m) {
        long cnt = 0, p = 1;
        while (true) {
            long high = m / p / 10;
            long cur  = (m / p) % 10;
            long low  = m % p;
            long c = high * p;
            if (cur > 1) c += p;
            else if (cur == 1) c += low + 1;
            cnt += c;
            if (cnt > CAP) return CAP;      // saturate: no overflow
            if (p > m / 10) break;          // p*10 would pass m
            p *= 10;
        }
        return cnt;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        long n = io.nextLong();
        long lo = 1, hi = 2_000_000_000_000_000_000L, ans = 0;
        while (lo <= hi) {
            long mid = lo + (hi - lo) / 2;
            if (ones(mid) <= n) { ans = mid; lo = mid + 1; }
            else hi = mid - 1;
        }
        io.println(ans);
        io.flush();
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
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
| Simulate every number | `O(ans · log ans)` | `O(1)` | ~160 years — TLE |
| Binary search + formula | `O(log²ans)` | `O(1)` | ~1100 ops — instant |

`log₂(2·10¹⁸) ≈ 61` search steps, each running a 19-column count:
roughly 1160 arithmetic operations for the whole program.

---

## 7. Gotchas

- **Overflow is the real enemy, not the algorithm.** `f(1, 2·10¹⁸)` is
  about `3.6·10¹⁸` — fine — but a naive accumulator that keeps adding
  before checking can pass `9.2·10¹⁸`. Clamp at `CAP = 4·10¹⁸` after
  every column; then `cnt + c ≤ 4·10¹⁸ + 2·10¹⁸ < Long.MAX_VALUE`.
- **`p *= 10` overflows silently.** With `p = 10¹⁸`, `p * 10` wraps to
  a *negative* `long`, and a loop guarded by `while (p <= m)` will
  happily keep going. Guard with `if (p > m / 10) break;` instead — it
  never multiplies past `m`.
- **`lo + (hi − lo) / 2`, not `(lo + hi) / 2`.** With `hi = 2·10¹⁸`
  the plain midpoint overflows on the very first iteration.
- **Do not check all ten digits "to be safe" by looping `f(d, m)` for
  `d = 0…9`.** It is correct, just 10× slower — and writing the `d = 0`
  branch is where the off-by-one lives (`(high − 1) · p`, because a
  number never starts with `0`). Digit `1` alone is provably enough.
- **`n = 1` must print `9`, not `1`.** The budget is *per key*, not
  total keystrokes, so all of `1 … 9` is free.

---

## 8. Interview angle

- **What is probed:** can you spot "binary search on the answer" when
  the statement never mentions searching? The tell is a monotone
  predicate over a huge integer range with a cheap checker.
- **The follow-up they ask next:** *"count how many times digit `d`
  appears in `1 … m`"* — that is LeetCode 233 verbatim, and it is the
  checker you just wrote. Be ready to derive the
  `high / cur / low` split at the whiteboard without notes.
- **Second follow-up:** *"now each key has its own budget `n_d`."* The
  monotone-predicate argument survives untouched; only the check
  changes to all ten digits, so the same binary search still works.
- **Transfer:** the pattern is Koko Eating Bananas (875) / Split Array
  Largest Sum (410) — "binary search the answer, verify in `O(f)`".
  The digit formula transfers to every "count numbers with property P
  up to `m`" question, which is the entry point to digit DP.

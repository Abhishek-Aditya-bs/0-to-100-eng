# 22. Counting Numbers

> **CSES 2220** · [Task page](https://cses.fi/problemset/task/2220)
> **Difficulty** ★★★★☆ · **Pattern** Digit DP with a tight flag
> **LeetCode cousin** Numbers At Most N Given Digit Set — LC 902
> **Harness** BufferedReader is fine (FastIO shown, per toolkit §3)

## 1. The problem

Count the integers `x` with `a ≤ x ≤ b` whose decimal representation
has **no two adjacent equal digits**. So `121` counts, `122` does not,
and every single-digit number counts trivially.

**Input.** One line with two integers `a` and `b`.

**Output.** One integer — how many numbers in `[a, b]` qualify.

| Quantity | Bound |
|---|---|
| `a`, `b` | `0 ≤ a ≤ b ≤ 10¹⁸` |
| Digits in `b` | up to 19 |
| Answer size | up to ~`1.7·10¹⁷`, fits in `long` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input:
123 321

Output:
171
```

Of the 199 numbers from 123 to 321, the 28 rejects are the ones with a
repeated adjacent pair — `133`, `144`, `211`, `221`, `223`, `300`, and
so on — leaving 171.

## 2. What is really being asked

**The range is `10¹⁸` wide, so nothing may be enumerated.** That single
fact rules out every loop over `x` and forces a counting argument. The
toolkit's budget table is explicit: at `10¹⁸` you get `O(log n)`.

**Turn the range into a difference.** Define `count(x)` as the number
of qualifying integers in `[0, x]`. Then the answer is
`count(b) − count(a−1)`. One function, called twice — and `a = 0` is
the only edge case, since `count(−1)` must return `0`.

**Then build the number digit by digit.** This is **digit DP**: walk
the decimal string of `x` from the most significant digit, choosing
each digit in turn, and count completions instead of enumerating them.
The property "no two adjacent equal digits" only ever looks one digit
back, so the state is tiny.

**Two bookkeeping flags carry everything.** `last` is the previous
digit (so the next one can avoid it), and `tight` says whether the
prefix chosen so far exactly matches `x`'s prefix. The moment you go
strictly below `x`, `tight` drops and every remaining position is free
— which is exactly when memoisation kicks in.

## 3. Brute force

**The honest first idea.** Loop `x` from `a` to `b`, stringify, and
check adjacent characters. It is four lines and obviously correct.

**Cost.** Time `O((b − a) · 19)`, space `O(1)`.

```
b − a = 10¹⁸ numbers, ~19 char comparisons each
Java does ~10⁸ simple ops/s  ⇒  ~2·10¹¹ s  ⇒  ~6000 years
```

Even at a generous `10⁹` ops/s this is off by eleven orders of
magnitude. No constant-factor work rescues it — the loop itself is the
wrong shape.

**Worth noting:** for `b ≤ 10⁷` the brute force is genuinely fine and
is the right thing to write as a cross-check. Keep it as a test
oracle, which is how the solution below was validated.

## 4. Optimal approach

**The tight path.** Every number in `[0, x]` either matches `x` on a
prefix and then goes strictly lower, or equals `x` exactly. That gives
one branch point per digit position:

```
   digits of x = 321:   3        2        1
                        │        │        │
   pos 0:  d ∈ {0,1,2} ─────────────────► FREE from here, memoised
           d = 3  ───┐
                     ▼
   pos 1:  d ∈ {0,1} ──────────────────► FREE from here, memoised
           d = 2  ───┐   (d ≠ 3 is checked)
                     ▼
   pos 2:  d ∈ {0}   ──────────────────► FREE from here, memoised
           d = 1  ───┐   (d ≠ 2 is checked)
                     ▼
   pos 3:  end of string ──────────────► x itself qualifies: +1
```

There are only 19 tight states in total — one per position — so the
tight branch is never the bottleneck. All the counting happens in the
free branches, and those repeat, which is what the memo table stores.

**The DP, stated flat:**

| Piece | Definition |
|---|---|
| State | `go(pos, last, tight)` — digits chosen, previous digit, flag |
| Transition | try `d = 0 … hi`, skip `d == last`, recurse at `pos+1` |
| Base case | `pos == len` ⇒ return `1` (one complete number built) |
| Answer | `count(b) − count(a−1)`; `count(x) = go(0, 10, true)` |
| Order | recursion from `pos = 0` downward, memo on `!tight` |

**Read it as:** "how many ways can I finish this number from position
`pos`, given the previous digit was `last` and I am (or am not) still
hugging the upper bound".

- `pos` — index into the decimal string of `x`, `0` is most significant
- `last` — previous digit `0…9`, or the sentinel `10` for "nothing
  significant has been placed yet"
- `tight` — `true` while the prefix equals `x`'s prefix; then the next
  digit is capped at `x[pos]`, otherwise it is capped at 9
- `hi` — that cap, `x[pos]` when tight, else `9`

**Leading zeros are the trap, and the sentinel handles them.** While
the number has not started, repeated zeros are not a violation — `007`
is just `7`. Keeping `last = 10` through the leading zeros makes the
`d == last` test pass harmlessly, and the flag flips the moment a
non-zero digit appears. Because `last == 10` happens **exactly** when
the number has not started, no separate `started` boolean is needed.

**Invariant.** `go(pos, last, tight)` counts the valid completions of
the current prefix, and it depends on the prefix only through `last`
and `tight` — which is why memoising on `(pos, last)` for `!tight` is
sound.

**A pleasant simplification.** Once the number has started and `tight`
is gone, each remaining position has exactly 9 legal digits (anything
but `last`). So a free suffix of `k` digits has `9ᵏ` completions:
`1, 9, 81, 729, …`. The memo table rediscovers this, but knowing it
lets you sanity-check any row by hand.

**The sample, decomposed.** `count(321)` splits into blocks you can
verify on paper:

```
 block        good   why
 0 … 9          10   every 1-digit number qualifies
 10 … 99        81   9 leading digits × 9 second digits
 100 … 199      81   d1 = 1, then 9 × 9
 200 … 299      81   d1 = 2, then 9 × 9
 300 … 321      20   18 from 30x and 31x, plus 320 and 321
              -----
 count(321)    273
 count(122)    102   10 + 81 + 11, the same walk stopped at 122
 answer        171   273 − 102
```

The `300 … 321` row is the tight path doing its work: `d2 ∈ {0,1}`
leaves the suffix free (`2 × 9 = 18`), then `d2 = 2` stays tight and
allows only `d3 ∈ {0,1}` — both differ from 2 — for the final 2.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static char[] s;
    static long[][] memo;   // [pos][last]; last = 10 = not started

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        long a = io.nextLong();
        long b = io.nextLong();
        io.println(count(b) - count(a - 1));
        io.flush();
    }

    // good numbers in [0, x]; x < 0 gives 0
    static long count(long x) {
        if (x < 0) return 0;
        s = Long.toString(x).toCharArray();
        memo = new long[s.length][11];
        for (long[] row : memo) Arrays.fill(row, -1);
        return go(0, 10, true);
    }

    static long go(int pos, int last, boolean tight) {
        if (pos == s.length) return 1;
        if (!tight && memo[pos][last] >= 0) return memo[pos][last];
        int hi = tight ? s[pos] - '0' : 9;
        long res = 0;
        for (int d = 0; d <= hi; d++) {
            if (d == last) continue;
            int nl = (last == 10 && d == 0) ? 10 : d;
            res += go(pos + 1, nl, tight && d == hi);
        }
        if (!tight) memo[pos][last] = res;
        return res;
    }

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
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at b = 10¹⁸ |
|---|---|---|---|
| Loop over `[a, b]` | `O((b−a)·19)` | `O(1)` | ~6000 years, TLE |
| Digit DP | `O(19 · 11 · 10)` | `O(19 · 11)` | ~2000 ops, instant |

Call it `O(D · S · 10)` where `D = 19` is the digit count and
`S = 11` the states per position. Two calls to `count` and the whole
program does about four thousand operations — the JVM spends longer
starting up than solving the problem.

## 7. Gotchas

- **`a = 0` makes `a − 1` negative.** `count(−1)` must return `0`, not
  crash and not count `0`. Guard it at the top of `count`.
- **Leading zeros are not repeats.** Without the `last = 10` sentinel,
  the number `7` is reached through `0007` and the zeros look like
  adjacent equal digits, so every short number gets miscounted.
- **Never memoise a `tight` state.** Tight results depend on `x`'s
  actual digits, not just `(pos, last)`. Caching them silently poisons
  the second call to `count`, and the sample still passes because the
  memo is rebuilt per call — the bug shows only on some later test.
- **Reset the memo between `count(b)` and `count(a−1)`.** The two
  numbers have different lengths; reusing a stale table is the
  classic "works on the sample, fails on test 3" failure.
- **`b ≤ 10¹⁸` fits in `long`** (max `9.2·10¹⁸`) but not in `int`.
  Read with `nextLong`, print a `long` (toolkit trap 3).
- **`0` itself counts.** `count(0)` must be `1`. Check it before
  submitting — it is the cheapest possible test.

## 8. Interview angle

- The signal being tested is whether you **reduce `[a, b]` to two
  prefix counts** without being told. Say "`f(b) − f(a−1)`" in the
  first thirty seconds and the rest of the interview is implementation.
- The follow-up is always a different digit predicate — **"no digit
  appears twice anywhere"** (state becomes a 10-bit mask), **"digit sum
  divisible by k"** (state becomes a residue), **"contains the
  substring 13"**. The skeleton never changes; only `last` changes
  shape. Practise swapping it.
- A sharp interviewer asks **"why is `tight` not part of the memo
  key?"** The answer — there are only `D` tight states, one per
  position, so caching them buys nothing and costs correctness — is
  the sentence that separates people who understand digit DP from
  people who copied it.
- Transfers to LC 902 Numbers At Most N Given Digit Set, LC 233 Number
  of Digit One, and LC 600 Non-negative Integers without Consecutive
  Ones (the same adjacency rule, in base 2).

# 11. Coin Piles

> **CSES 1754** · [Task page](https://cses.fi/problemset/task/1754)
> **Difficulty** ★★☆☆☆ · **Pattern** Solve a 2×2 integer system
> **LeetCode cousin** Water and Jug Problem — LC 365
> **Harness** FastIO required

## 1. The problem

You have two piles holding `a` and `b` coins. One move removes either
**one coin from the left pile and two from the right**, or **two from
the left and one from the right**. Decide whether some sequence of
moves empties both piles simultaneously.

**Input.** First line: `t`, the number of tests. Then `t` lines, each
with two integers `a` and `b`.

**Output.** For each test, `YES` if both piles can be emptied,
otherwise `NO`.

| Quantity | Bound |
|---|---|
| `t` | `1 ≤ t ≤ 10⁵` |
| `a`, `b` | `0 ≤ a, b ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
3
2 1
2 2
3 3

Output:
YES
NO
YES
```

`(2,1)` needs one move of type "take 2 left, 1 right" — done. `(2,2)`
removes 3 coins per move and 4 is not a multiple of 3, so it is
impossible. `(3,3)` takes one move of each type: `(3,3) → (2,1) →
(0,0)`.

## 2. What is really being asked

**Order does not matter — only the tally does.** Every move is one of
exactly two vectors, `(−1, −2)` or `(−2, −1)`. Applying them in a
different sequence reaches the same final pair, so the entire history
of the game collapses into two numbers: how many times you used each
move type.

**That turns a search problem into an equation.** Call the counts `x`
and `y`. Emptying both piles means `a` and `b` are exactly consumed:
`a = x + 2y` and `b = 2x + y`. The question "can this game be won"
becomes "does this 2×2 linear system have a **non-negative integer**
solution".

**The two words that carry all the weight are "non-negative" and
"integer".** Over the rationals the system always has a solution — the
matrix is invertible. Feasibility is entirely about whether that
solution lands on a lattice point in the first quadrant, and those two
conditions turn out to be one divisibility test and one ratio test.

## 3. Brute force

**The honest first idea.** Search the state space: from `(a, b)` try
both moves, recurse, memoise on the pair, and see whether `(0, 0)` is
reachable.

**Cost.** Time and space `O(a · b)` distinct states in the worst case.

```
a, b ≤ 10⁹  ⇒  up to 10¹⁸ reachable pairs
Java does ~10⁸ simple ops/s  ⇒  ~10¹⁰ s  ⇒  TLE, and MLE first
```

**The sharper brute force.** Notice that fixing `x` fixes everything:
`y = (a − x) / 2` from the first equation. So loop `x` from `0` to `a`
and check whether the remainders work out. That is `O(a)` per test.

```
per test:  up to 10⁹ iterations
t = 10⁵ tests  ⇒  10¹⁴ iterations total
Java does ~10⁸ simple ops/s  ⇒  ~10⁶ s  ⇒  TLE (limit 1.00 s)
```

Both die. With `t = 10⁵` and a 1.00 s budget the per-test work must be
`O(1)` — which tells you a closed form exists before you find it.

## 4. Optimal approach

**Write the system down and solve it.**

```
┌───────────────────────────────────────────────┐
│ move A : left −1, right −2    used x times    │
│ move B : left −2, right −1    used y times    │
├───────────────────────────────────────────────┤
│      a = 1·x + 2·y                            │
│      b = 2·x + 1·y                            │
└───────────────────────────────────────────────┘

   add the two          ⇒  a + b = 3(x + y)
   2·(second) − (first) ⇒  2b − a = 3x
   2·(first) − (second) ⇒  2a − b = 3y
```

**Read it as:** every move removes exactly 3 coins in total, and each
move count is recoverable in closed form from `a` and `b`.

- `x` — how many times you use "1 left, 2 right"
- `y` — how many times you use "2 left, 1 right"

**Condition 1 — integrality.** `x = (2b − a)/3` must be a whole
number. Since `2b − a ≡ −(a + b) (mod 3)`, this is the same as
`(a + b) mod 3 == 0`. One test covers both `x` and `y`.

**Condition 2 — non-negativity.** `x ≥ 0` means `2b ≥ a`; `y ≥ 0`
means `2a ≥ b`. Together: **neither pile may be more than twice the
other**, i.e. `max(a, b) ≤ 2 · min(a, b)`.

```
 b ▲              b = 2a
   │            ╱
   │          ╱   ·(1,5)  NO — right pile more than twice the left
   │        ╱ ▓▓▓▓▓▓▓
   │      ╱▓▓▓▓▓▓▓▓▓▓▓▓▓
   │    ╱▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓───────  a = 2b
   │  ╱▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓
   │╱▓▓▓▓▓▓▓▓▓▓▓
   └────────────────────────────────▶ a
         ▓ = the feasible cone, a/2 ≤ b ≤ 2a
```

**Worked check — `(4, 5)`:** `a + b = 9`, divisible by 3 ✓.
`max = 5 ≤ 2·4 = 8` ✓ → YES. And indeed `x = (10−4)/3 = 2`,
`y = (8−5)/3 = 1`: two A-moves and one B-move remove
`2·1 + 1·2 = 4` from the left and `2·2 + 1·1 = 5` from the right.

**Worked check — `(1, 5)`:** `a + b = 6`, divisible by 3 ✓ — the
divisibility test alone would wrongly say YES. But `5 > 2·1`, so
`x = (10−1)/3 = 3` and `y = (2−5)/3 = −1`. Negative move counts are
meaningless → NO. **This is exactly the test that catches a
half-finished solution.**

**The steps.**

1. Read `a` and `b` as `long`.
2. Reject unless `(a + b) % 3 == 0`.
3. Reject unless `max(a, b) ≤ 2 · min(a, b)`.
4. Otherwise print `YES`.

**Invariant.** Every move preserves `(a + b) mod 3` and can change the
ratio `a : b` by only a bounded step, so the two conditions above are
exactly the conserved quantities that survive to `(0, 0)`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int t = (int) io.nextLong();
        for (int i = 0; i < t; i++) {
            long a = io.nextLong();
            long b = io.nextLong();
            long lo = Math.min(a, b);
            long hi = Math.max(a, b);
            // long on purpose: a + b reaches 2e9 > Integer.MAX
            boolean ok = (a + b) % 3 == 0 && hi <= 2 * lo;
            io.println(ok ? "YES" : "NO");
        }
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

## 6. Complexity

| Approach | Time (all tests) | Space | Verdict |
|---|---|---|---|
| Memoised state search | `O(t · a · b)` | `O(a · b)` | MLE instantly |
| Loop over x per test | `O(t · a)` | `O(1)` | ~10⁶ s, TLE |
| Closed form | `O(t)` | `O(1)` | 10⁵ tests, passes |

## 7. Gotchas

- **`a + b` overflows `int`.** Both reach `10⁹`, so the sum reaches
  `2·10⁹` and `Integer.MAX_VALUE` is `2 147 483 647`. Reading into
  `int` and writing `(a + b) % 3` gives a *negative* remainder on the
  largest tests and prints `NO` where the answer is `YES`.
- **`2 * lo` overflows `int` for the same reason.** Dodging it with
  `hi / 2 <= lo` is subtly wrong for odd `hi`: `hi = 5, lo = 2` gives
  `2 <= 2` true, yet `5 > 4`. Multiply, do not divide.
- **The divisibility test alone is not enough.** `(1, 5)` passes it
  and is impossible. Roughly half of wrong submissions here stop at
  the `% 3` check.
- **`a = b = 0` must print `YES`.** Zero moves is a valid sequence,
  and the formula handles it — check rather than trust.
- **`println` inside the loop is a TLE.** With `t = 10⁵`,
  `System.out.println` per test is `10⁵` syscalls. The `StringBuilder`
  in `FastIO` is not decoration here; it is the difference between
  accepted and 1.5 s.

## 8. Interview angle

- **What is probed:** do you see that a reachability question over
  commuting moves is a linear system? "The moves commute, so only the
  multiset of moves matters" is the entire solution, in ten seconds.
- **The follow-up:** "now the moves are `(−1, −3)` and `(−3, −1)`."
  Same derivation, different constants: sum divisible by 4, and
  `max ≤ 3 · min`. If your answer was a memorised rule you are stuck;
  if it was the derivation you re-run it in thirty seconds.
- **Transfers to:** LC 365 (Water and Jug, which is Bézout/gcd) and
  every "can this multiset of operations reach a target" puzzle where
  the trick is to find the conserved quantity modulo something.

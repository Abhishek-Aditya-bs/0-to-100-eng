# 29. Moving Robots

> **CSES 1726** · [Task page](https://cses.fi/problemset/task/1726)
> **Difficulty** ★★★☆☆ · **Pattern** Linearity of expectation + walk DP
> **LeetCode cousin** Knight Probability in Chessboard (LC 688)
> **Harness** BufferedReader is fine — one integer on input

## 1. The problem

Every square of an `8 × 8` board starts with one robot, so 64 robots.
Each robot independently takes `k` steps. On each step it picks one of
the directions **left, right, up, down that stay on the board**,
uniformly at random, and moves. Several robots may share a square.
Print the **expected number of empty squares** after `k` turns.

**Input.** One line: `k`.

**Output.** The expectation, **rounded to six decimal places**
(rounding half to even) — e.g. `23.120740`, with the trailing zero.

| Quantity | Range |
|---|---|
| `k` (turns) | `1 ≤ k ≤ 100` |
| board | fixed `8 × 8`, 64 squares |
| robots | exactly 64, one per starting square |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
10

Output:
23.120740
```

After ten turns, on average about 23 of the 64 squares hold no robot.

## 2. What is really being asked

**Linearity of expectation turns one hard question into 64 easy ones.**
Let `X_s = 1` if square `s` is empty and `0` otherwise. Then

```
E[ number of empty squares ] = E[ Σ_s X_s ] = Σ_s P(square s is empty)
```

**Read it as:** expectation adds up even when the pieces are tangled
together. Whether `a1` is empty is *heavily* correlated with whether
`a2` is empty, and it does not matter at all: `E[A+B] = E[A] + E[B]`
needs no independence whatsoever.

- `X_s` — the indicator variable for "square `s` is empty"
- `P(X_s = 1) = E[X_s]`, because `X_s` only takes the values 0 and 1

**Independence *between robots* is what gives the product.** For one
fixed square `s`:

```
P(s is empty) = Π_{t=1..64} ( 1 − p_t(s) )
```

where `p_t(s)` is the probability that the robot which started on square
`t` sits on `s` after `k` steps. The robots never interact, so these 64
events genuinely are independent and the product is legitimate.

**And `p_t(s)` is just a random walk on a graph.** The board is a graph
whose vertices are squares and whose edges are the legal moves. One
robot performs a `k`-step simple random walk from `t`. That is a DP over
64 cells, run `k` times — nothing more.

**The trap in "chooses among those where it can move".** The walk is
**not** uniform over four directions: a corner has two legal moves, an
edge square three, an interior square four. The transition probability
is `1/deg(c)`, and `deg` varies across the board.

## 3. Brute force

**The honest first idea.** Simulate the joint state: where all 64 robots
are, after each step.

**Cost.** The joint state space is `64⁶⁴`.

```
64⁶⁴ = 2³⁸⁴ ≈ 4 × 10¹¹⁵ joint configurations
```

Dead on arrival, and it is solving a question nobody asked — you never
need the joint distribution, only 64 marginals.

**The plausible-looking repair: Monte Carlo.** Simulate `T` random
trials and average the empty count.

**Cost.** Time `O(T · 64 · k)`, and the accuracy is the problem:

```
standard error ≈ σ / √T,  σ ≈ 2 empty squares
six decimals need error < 5 × 10⁻⁷
⇒ T ≈ (2 / 5·10⁻⁷)² = 1.6 × 10¹³ trials   ⇒  hopeless
```

**Read it as:** Monte Carlo buys one extra decimal digit per 100× more
work. Six exact digits is the wrong job for sampling — this is the
number one reason to reach for an exact DP instead.

## 4. Optimal approach

**Step 1 — the degree map, because it drives everything.**

```
      a  b  c  d  e  f  g  h
   8  2  3  3  3  3  3  3  2      4 corners   deg 2
   7  3  4  4  4  4  4  4  3     24 edges     deg 3
   6  3  4  4  4  4  4  4  3     36 interior  deg 4
   5  3  4  4  4  4  4  4  3
   4  3  4  4  4  4  4  4  3     Σ deg = 8 + 72 + 144 = 224
   3  3  4  4  4  4  4  4  3            = 2 × 112 edges ✓
   2  3  4  4  4  4  4  4  3
   1  2  3  3  3  3  3  3  2
```

**Step 2 — one robot's distribution, by DP.** For a fixed start `t`,
hold a vector `cur[64]` of probabilities and push it forward `k` times:

```
next[m] += cur[c] / deg(c)      for every legal move c → m
```

**Read it as:** the mass sitting on `c` splits equally among that
square's legal neighbours. `Σ cur = 1` at every step, which is the
cheapest possible assertion to check.

- `deg(c)` — the number of on-board neighbours of square `c`
- `cur[c]` after `i` steps — `P(robot is on c | started at t)`

**Step 3 — the hand-check at `k = 1`, corner `a1`.** Which robots could
be standing on `a1` after one turn?

```
a1's neighbours are a2 and b1, both edge squares of degree 3.
The robot that started ON a1 must leave, so it contributes 0.
No other robot is within one step.

P(a1 empty) = (1 − 1/3) · (1 − 1/3) = 4/9 = 0.4444…
```

Doing that for all 64 squares gives `19.673611` at `k = 1` — which the
program reproduces exactly.

**Step 4 — the parity fact worth noticing.** The grid graph is
bipartite: colour the squares like a chessboard and every move flips
the colour. So after `k` steps a robot is on a square whose colour is
`colour(t) XOR (k mod 2)`. Half the 64 factors in the product are
therefore exactly `1 − 0 = 1` for any given `s`. The code does not need
to exploit this, but it is the sanity check that catches a wrong
transition instantly.

**Step 5 — assemble.**

```
for each target square s:
    empty = 1
    for each start t:  empty *= (1 − p_t(s))
    answer += empty
```

**Step 6 — the budget.**

```
DP:      64 starts × 100 steps × 64 cells × 4 dirs = 1.6 × 10⁶
combine: 64 squares × 64 starts                    = 4 × 10³
memory:  64 × 64 doubles                           = 32 kB
```

Measured at `k = 100`: **~60 ms**, nearly all of it JVM startup. At
`1.6·10⁶` primitive-array operations this is three orders of magnitude
inside the `~10⁸ ops/s` line of 00-Java-Toolkit.md §5.

**Optional 6× saving:** under the board's 8-element symmetry group there
are only **10** distinct squares, so ten DP runs suffice. At 1.6 million
operations there is no reason to bother — but naming the orbit count is
the sort of thing an interviewer enjoys.

**Invariant.** After every step, `Σ_c cur[c] = 1` exactly (up to
floating-point noise). A robot never leaves the board and never
disappears.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;

public class Main {

    static final int[] DR = {-1, 1, 0, 0};
    static final int[] DC = {0, 0, -1, 1};

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int k = io.nextInt();

        int[] deg = new int[64];      // 2 corner, 3 edge, 4 in
        for (int c = 0; c < 64; c++) {
            int r = c >> 3, q = c & 7, d = 0;
            for (int m = 0; m < 4; m++) {
                int nr = r + DR[m], nc = q + DC[m];
                if (nr >= 0 && nr < 8 && nc >= 0 && nc < 8) d++;
            }
            deg[c] = d;
        }

        // prob[t][s] = P(robot started at t is on s after k steps)
        double[][] prob = new double[64][];
        for (int start = 0; start < 64; start++) {
            double[] cur = new double[64];
            cur[start] = 1.0;
            for (int step = 0; step < k; step++) {
                double[] nx = new double[64];
                for (int c = 0; c < 64; c++) {
                    double p = cur[c];
                    if (p == 0.0) continue;
                    int r = c >> 3, q = c & 7;
                    double share = p / deg[c];   // must move
                    for (int m = 0; m < 4; m++) {
                        int nr = r + DR[m], nc = q + DC[m];
                        if (nr < 0 || nr > 7) continue;
                        if (nc < 0 || nc > 7) continue;
                        nx[nr * 8 + nc] += share;
                    }
                }
                cur = nx;
            }
            prob[start] = cur;
        }

        double ans = 0.0;                  // linearity of expectation
        for (int s = 0; s < 64; s++) {
            double empty = 1.0;            // robots are independent
            for (int t = 0; t < 64; t++) empty *= 1.0 - prob[t][s];
            ans += empty;
        }
        // six decimals, rounded half to even, locale-independent
        System.out.println(new BigDecimal(ans)
            .setScale(6, RoundingMode.HALF_EVEN).toPlainString());
    }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max k |
|---|---|---|---|
| Joint simulation | `O(64⁶⁴)` | huge | `10¹¹⁵` — absurd |
| Monte Carlo | `O(T · 64 · k)` | `O(64)` | `10¹³` trials — TLE |
| Marginal DP | `O(64² · k)` | `O(64²)` | `1.6·10⁶`, ~60 ms |

## 7. Gotchas

- **A robot cannot stand still.** There is no "stay" option, so the
  outgoing mass is split over `deg(c)` neighbours and `nx[c]` gets
  nothing from `cur[c]`. Adding a fifth self-move changes every digit.
- **`deg` is 2, 3 or 4 — never a constant.** Dividing by 4 everywhere
  loses mass off the edges and the probabilities stop summing to 1.
  This is the single most common wrong answer here.
- **Include the robot that started on `s` in the product.** For even `k`
  it can walk away and come back, so `p_s(s) > 0`. Skipping `t = s` is
  correct only at `k = 1` — which is exactly the case you hand-check.
- **Round half to even, because the statement says so.** Java's
  `%.6f` rounds half **up**. Both agree unless the answer is an exact
  `…5` tie at the seventh decimal, which needs a reduced denominator of
  exactly `2⁷·5^b`. Proving that cannot happen for a 64-fold product of
  `1 − p` terms is more work than just writing
  `new BigDecimal(ans).setScale(6, RoundingMode.HALF_EVEN)` — and that
  also removes the `Locale` hazard `%f` carries.
- **Six decimals, always.** `toPlainString()` on a scale-6 `BigDecimal`
  keeps the trailing zero in `23.120740`; `Double.toString` does not.
- **Do not try to correct for "two robots on one square".** Collisions
  are allowed and the indicator `X_s` already accounts for them: `1 −
  P(nobody there)` needs no inclusion-exclusion.

## 8. Interview angle

- The probe is **"why can you multiply, and why can you add?"** Two
  different justifications, and mixing them up is the fail: you *add*
  across squares by linearity of expectation (no independence needed),
  and you *multiply* across robots because the robots really are
  independent. Say both sentences separately.
- The follow-up is **"now `k = 10⁹`"**. The 64 DP layers become a
  `64 × 64` stochastic matrix `P`, and you want `P^k` — matrix
  exponentiation in `O(64³ log k) ≈ 8·10⁶`. That is the same machine as
  CSES 1723/1724 in the ordinary `(+, ·)` semiring.
- The next follow-up is **"what happens as `k → ∞`?"** A walk on an
  undirected graph has stationary distribution `π(v) = deg(v)/Σdeg =
  deg(v)/224`. The grid is bipartite, so the walk is periodic and
  `p_t(s)` oscillates — yet the answer still settles, at `23.5568…`.
- Transfers to LC 688 (Knight Probability in Chessboard) — same board,
  same per-step DP, and the only real difference is that a knight's
  degree map is uglier.

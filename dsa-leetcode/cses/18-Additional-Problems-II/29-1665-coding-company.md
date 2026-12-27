# 29. Coding Company

> **CSES 1665** · [Task page](https://cses.fi/problemset/task/1665)
> **Difficulty** ★★★★★ · **Pattern** Open-group DP over sorted values
> **LeetCode cousin** none — pure CP (nearest: Allocate Mailboxes, 1478)
> **Harness** BufferedReader is fine (`n ≤ 100`)

---

## 1. The problem

`n` coders have skill levels `t₁ … tₙ`. Split **all** of them into
teams. A team's penalty is `best − worst` skill inside it. Count the
divisions whose penalties sum to at most `x`, modulo `10⁹ + 7`.

**Input** — line 1: `n` and `x`. Line 2: `t₁ … tₙ`.

**Output** — one integer: the count mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 100` |
| `x` | `0 ≤ x ≤ 5000` |
| `tᵢ` | `0 ≤ tᵢ ≤ 100` |
| Time limit | 1.00 s |

**Example**

```
Input        Output
3 2          3
2 5 3
```

The five divisions of `{2,3,5}` cost `0` (all singletons), `1`
(`{2,3}|{5}`), `2` (`{3,5}|{2}`), `3` (`{2,5}|{3}`) and `3` (all
together). Three of them are `≤ 2`.

---

## 2. What is really being asked

**This is a set-partition count, not a subset count.** Teams are an
unordered partition of all `n` coders, so the raw count is the Bell
number `B(n)` — `B(100) ≈ 4.8·10¹¹⁵`. You are filtering that universe
by a cost, so you need a DP that builds partitions incrementally.

**Sort, then make the cost telescope.** After sorting, a team's penalty
is the sum of the consecutive gaps it spans:

```
cost = Σ over teams (max − min)
     = Σ over gaps gᵢ · (number of teams spanning gap i)
```

**Read it as:** instead of asking each team for its span at the end,
charge every gap once for every team that straddles it.

- `gᵢ = t[i+1] − t[i]` after sorting, so `Σgᵢ` is the whole range
- "spanning gap `i`" — the team has a member on both sides of it

That rewrite is the whole trick: it turns a global, per-team cost into a
**local** cost you can pay while sweeping left to right.

**So the state is "how many teams are currently open".** Sweep the
sorted coders. A team is *open* if it has already taken a coder but
will take another one later — exactly the teams that straddle the next
gap. Carry `(index, open teams, cost so far)` and the cost is payable
one gap at a time. Nothing else about the teams matters, because teams
are unlabelled and only their count crosses the gap.

**Do not assume teams are contiguous after sorting.** `{2,5}` and `{3}`
is a legal division and is counted; a "cut the sorted line into blocks"
DP would miss every interleaved partition and undercount badly.

---

## 3. Brute force

Enumerate every set partition, sum the penalties, compare with `x`.

**Cost.** Time `O(B(n) · n)`, space `O(n)`.

```
B(10)  = 115 975
B(20)  = 5.17·10¹³            ⇒  ~6 days
B(100) = 4.8·10¹¹⁵            ⇒  past every physical bound
```

**Read it as:** this brute force dies at `n ≈ 18`, nowhere near `100`.
It is still the right thing to write for `n ≤ 7` and diff against — the
open-group DP has four transitions and it is easy to get one wrong in a
way that only shows up on interleaved partitions.

A tempting shortcut — "sort, then only consider teams that are
contiguous blocks" — gives a clean `O(n²x)` DP and is simply wrong. It
happens to agree on the sample, which is exactly why it is dangerous:
on `t = [1,2,3,4]`, `x = 4` the true answer is `15` and the
contiguous-only DP returns `8`, because `{1,4}|{2,3}` (cost `3+1 = 4`)
and every other interleaved partition is invisible to it.

---

## 4. Optimal approach

Sort, then walk the coders left to right paying gaps as you cross them.

```
sorted t:    2 ─────── 3 ─────────────── 5
gap:              1              2

teams open across gap 1 : j₁    ⇒  pay j₁ · 1
teams open across gap 2 : j₂    ⇒  pay j₂ · 2
```

**Step 1 — the four moves at coder `i+1`, with `j` teams open.**

```
(a) start a new team, leave it open       j → j+1   ×1
(b) start a team of one, close it now     j → j     ×1
(c) join an open team, leave it open      j → j     ×j
(d) join an open team and close it        j → j−1   ×j
```

**Read it as:** the coder either founds a team or joins one of the `j`
open ones, and either way the team either stays open or shuts.

- the `×j` factors are "which open team" — teams are unlabelled, but
  the *coders already in them* differ, so the choices are distinct
- (b) and (c) both land on `j`, so implementations merge them into one
  `×(j+1)` edge

**Step 2 — pay the gap before applying the move.** Moving from coder `i`
to coder `i+1` costs `j · (t[i+1] − t[i])`, where `j` is the count
*before* coder `i+1` acts. A team founded at `i+1` did not straddle the
gap; a team closed at `i` no longer does. Drop any state whose cost
exceeds `x` — costs only ever grow.

**Step 3 — the state space is small.** `j ≤ i` (a team needs a founder)
and `j ≤ n − i` (every open team must be closed by a distinct later
coder), so `j ≤ n/2 = 50`. With `c ≤ x ≤ 5000` and `i ≤ 100`:

```
states      = 100 · 51 · 5001 ≈ 2.6·10⁷
transitions = 3 per state     ≈ 7.7·10⁷ ops   ⇒  ~0.1 s
```

**Step 4 — finish at `j = 0`.** A division with an open team is not a
division. Sum `dp[n][0][c]` over `c ≤ x`.

**Invariant.** `dp[i][j][c]` is the number of ways to assign the first
`i` sorted coders to teams such that exactly `j` teams are still
waiting for a member and the gaps crossed so far cost `c`.

**Trace on the sample** (`t = 2, 3, 5`, `x = 2`):

```
after t=2 :  (j=0,c=0)=1  (j=1,c=0)=1
after t=3 :  (j=0,c=0)=1  (j=1,c=0)=1  (j=0,c=1)=1
             (j=1,c=1)=2  (j=2,c=1)=1
gap to 5  :  cost rises by 2j, so (1,1)→3 and (2,1)→5 both
             exceed x = 2 and die; (1,0)→2 survives
after t=5 :  (j=0,c=0)=1  (j=0,c=1)=1  (j=0,c=2)=1
answer    :  1 + 1 + 1 = 3            ✓
```

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), x = io.nextInt();
        int[] t = new int[n];
        for (int i = 0; i < n; i++) t[i] = io.nextInt();
        Arrays.sort(t);

        int jm = n / 2 + 1;          // open groups never exceed n/2
        int[][] dp = new int[jm + 2][x + 1];
        int[][] nd = new int[jm + 2][x + 1];
        dp[0][0] = 1;

        for (int i = 0; i < n; i++) {
            int gap = i == 0 ? 0 : t[i] - t[i - 1];
            for (int[] row : nd) Arrays.fill(row, 0);
            int hi = Math.min(Math.min(i, n - i), jm);
            for (int j = 0; j <= hi; j++) {
                int add = j * gap;    // open teams span the gap
                int[] cur = dp[j];
                int[] up = nd[j + 1];    // open a brand new team
                int[] same = nd[j];   // singleton, or join+stay
                int[] down = j > 0 ? nd[j - 1] : null;  // join+shut
                for (int c = 0; c + add <= x; c++) {
                    long v = cur[c];
                    if (v == 0) continue;
                    int c2 = c + add;
                    up[c2] = (int) ((up[c2] + v) % MOD);
                    same[c2] = (int) ((same[c2] + v * (j + 1)) % MOD);
                    if (down != null)
                        down[c2] = (int) ((down[c2] + v * j) % MOD);
                }
            }
            int[][] sw = dp; dp = nd; nd = sw;
        }

        long ans = 0;
        for (int c = 0; c <= x; c++) ans += dp[0][c];
        io.println(ans % MOD);
        io.flush();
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

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate set partitions | `O(B(n)·n)` | `O(n)` | dead past `n ≈ 18` |
| Contiguous-blocks DP | `O(n²x)` | `O(nx)` | fast and **wrong** |
| Open-team DP | `O(n²x)` | `O(nx)` | `7.7·10⁷` ⇒ ~0.1 s |

The two `O(n²x)` rows differ only in whether the second dimension is
"where the last cut was" or "how many teams are open"; the second
admits interleaved teams and the first does not.

---

## 7. Gotchas

- **Sort first.** Every step assumes `t` is ascending; on raw input the
  gaps are meaningless and can even be negative.
- **`j ≤ n − i` is not an optimisation, it is a bound you need.** A run
  without it still gives the right answer (those states die at the end)
  but doubles the work; with `j` capped at `n/2` the DP fits the limit
  comfortably.
- **`v * (j + 1)` needs `long`.** `v < 10⁹` and `j + 1 ≤ 51` reach
  `5·10¹⁰`, twenty-five times the `int` ceiling (toolkit trap 3).
  Reduce mod `10⁹+7` before storing back into the `int` table.
- **Pay the gap before the move, not after.** Charging `j` *after*
  coder `i+1` has acted bills a brand-new team for a gap it never
  crossed, and silently inflates the cost.
- **Clear the next layer.** Reusing a rolling `int[][]` without
  `Arrays.fill` leaks counts from two coders ago — it passes the sample
  and fails everything else.
- `x = 0` is legal: the answer then counts divisions into teams of
  equal-skill coders only, which is `Π B(mᵢ)` over the multiplicities.
  A good self-test: `4 0 / 5 5 5 5` must print `B(4) = 15`.

---

## 8. Interview angle

- The probe is **"how do you make the penalty payable incrementally?"**
  The answer is the sorted-gap rewrite. Until the cost is local, no DP
  over coders can exist, and stating that is most of the solution.
- The expected follow-up is **"why does only the *number* of open teams
  matter?"** Because teams are unlabelled and the only thing a team
  contributes to the future is one unit of gap cost per gap it
  straddles. That is the definition of a sufficient statistic.
- A harder probe: **"bound `j`"**. `j ≤ min(i, n−i)` because every open
  team needs a distinct later coder to close it — the same counting
  argument that makes the DP fit in time.
- This is the "connected component / open-group DP" template: it also
  solves "count permutations with `k` adjacent pairs", "count ways to
  seat people with a distance penalty", and the sorted-gap cost family
  that LeetCode 1478 and 2547 live in.

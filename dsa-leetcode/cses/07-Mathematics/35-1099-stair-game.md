# 35. Stair Game

> **CSES 1099** · [Task page](https://cses.fi/problemset/task/1099)
> **Difficulty** ★★★★☆ · **Pattern** Staircase Nim — parity of distance
> **LeetCode cousin** none — pure CP (nearest is the Nim family)
> **Harness** FastIO required — up to `2·10⁵` answer lines

## 1. The problem

A staircase has `n` stairs numbered `1 … n`, stair `i` holding `pᵢ`
balls. A move picks a stair `k` with `k ≠ 1` and at least one ball, and
slides **any positive number** of its balls down to stair `k−1`. The
player who moves last wins. If no move exists at the start, the second
player wins.

**Input.** Line 1: `t`. Each test: a line with `n`, then a line with
`n` integers `p₁ … pₙ`.

**Output.** `first` or `second` per test, lower case.

| Quantity | Range |
|---|---|
| `t` (tests) | `1 ≤ t ≤ 2·10⁵` |
| `n` (stairs per test) | `1 ≤ n ≤ 2·10⁵` |
| `pᵢ` (balls on stair `i`) | `0 ≤ pᵢ ≤ 10⁹` — **zero is legal** |
| sum of all `n` | `≤ 2·10⁵` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:
3
3
0 2 1
4
1 1 1 1
2
5 3

Output:
first
second
first
```

Test 2 looks perfectly symmetric and is a loss; test 3 has eight balls
and is a win. Ball *count* clearly is not the invariant — position is.

## 2. What is really being asked

**Stair 1 is a grave, not a stair.** Balls that reach it can never move
again. The game ends when every ball is on stair 1, so `p₁` is pure
decoration — it does not appear in the answer at all.

**Half the remaining stairs are also decoration.** This is the part
that has to be *derived*, because it is not guessable: only the stairs
at an **odd distance from the floor** matter, and since stair `k` sits
at distance `k−1`, that means stairs `2, 4, 6, …` — the **even
indices**. Balls on stairs `3, 5, 7, …` are a tempo reserve the
opponent can always neutralise.

**With that, it is literally Nim.** Treat `p₂, p₄, p₆, …` as Nim heaps
and apply Bouton from file 33: the mover loses exactly when their XOR
is zero. Everything interesting happens in the proof that the odd
stairs can be ignored.

**The shape of the argument is a mirroring strategy** — the same device
behind "the second player wins by copying" puzzles. If you can always
undo your opponent's move without changing the invariant, their move
was not really a move.

## 3. Brute force

Memoise over the whole ball configuration. `win(p₁,…,pₙ)` is true if
some slide reaches a losing configuration.

**Cost.** Time and space `O(Π (pᵢ + 1))`.

```
n = 2·10⁵ stairs, each up to 10⁹ balls
states ≈ (10⁹)^(2·10⁵)  — a number with 1.8 million digits
even n = 4, pᵢ ≤ 30  ⇒  31⁴ ≈ 10⁶ states, already sluggish
```

As with file 33, the brute force earns its keep at tiny sizes. Run it
on `n = 3` with `pᵢ ≤ 4` and print the `L` positions:

```
  n = 3, every pᵢ ≤ 4, all 125 configurations enumerated:

     L  exactly when  p₂ = 0        p₁ and p₃ never matter
     (4,0,4) → L      (0,1,0) → W      (4,2,4) → W
```

Three stairs, and the verdict depends on stair 2 alone. That is the
clue: extend to `n = 4` and the rule becomes `L ⇔ p₂ XOR p₄ = 0`,
which is Nim on the even-numbered stairs.

## 4. Optimal approach

**Step 1 — draw the staircase and label by distance to the floor.**

```
  stair 5   ·          distance 4  (even)  → ignored
  stair 4   ● ●        distance 3  (odd)   → NIM HEAP
  stair 3   ●          distance 2  (even)  → ignored
  stair 2   ● ● ●      distance 1  (odd)   → NIM HEAP
  stair 1   ● ● ● ●    distance 0          → the grave
                ↓ every move slides balls exactly one stair down
```

**Read it as:** the Nim heaps are the stairs an odd number of steps
above the floor, which are the even-numbered stairs.

**Step 2 — the mirroring argument, in one picture.**

```
  opponent slides 3 balls   stair 3 → stair 2   heap 2 grows by 3
  you reply,  3 balls       stair 2 → stair 1   heap 2 shrinks by 3
  ──────────────────────────────────────────────────────────────
  nim-sum of the even stairs: unchanged; balls: strictly lower
```

A move *out of* an ignored stair only feeds a counted heap, and you can
always eat exactly what was fed. So ignored stairs cannot create
tempo — they can only waste it.

**Step 3 — the three facts, exactly as in Bouton.** Let
`s = p₂ ^ p₄ ^ p₆ ^ …`.

**(a) Terminal.** No move exists only when every ball sits on stair 1,
so every counted heap is 0 and `s = 0`. The mover has lost, matching
the statement's "if there are no possible moves at all, the second
player wins".

**(b) Every move flips `s` away from 0.** A slide from stair `k` to
`k−1` touches **exactly one** counted heap:

```
k even  →  counted heap k shrinks by m > 0
k odd   →  counted heap k−1 grows by m > 0   (stair k is ignored)
```

One heap changes value, so `s` changes value. From `s = 0` you land on
`s ≠ 0`, always.

**(c) From `s ≠ 0` some move reaches `s = 0`.** Apply file 33 §4(c) to
the counted heaps: take `h` = highest set bit of `s`, find an even
stair `k` with bit `h` set in `p_k`, and slide `p_k − (p_k ^ s)` balls
from stair `k` down to `k−1`. That count is positive, and `k ≥ 2` so
the slide is legal.

**(d) The game is finite.** The potential `Σ pₖ · (k−1)` is a
non-negative integer that strictly drops on every move, so no play
lasts forever and the induction in (a)–(c) is well founded. ∎

**Step 4 — check all three samples.**

```
test 1:  0 2 1    counted = {p₂} = {2}        s = 2 ≠ 0  ⇒ first
test 2:  1 1 1 1  counted = {p₂,p₄} = {1,1}   s = 0      ⇒ second
test 3:  5 3      counted = {p₂} = {3}        s = 3 ≠ 0  ⇒ first
```

**Step 5 — play test-1-like position `0 1 1` out to the end**, to see
the ignored stair do nothing:

```
  start   [0,1,1]  s = 1 ≠ 0   first to move
  first:  stair 2 → 1, one ball   [1,0,1]   s = 0
  second: stair 3 → 2, one ball   [1,1,0]   s = 1   (forced)
  first:  stair 2 → 1, one ball   [2,0,0]   s = 0
  second: no legal move           ⇒ first made the last move, wins
```

**Invariant.** After each of the winning player's moves, the XOR of the
even-numbered stairs is zero, and the potential `Σ pₖ·(k−1)` has
strictly decreased.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int t = io.nextInt();
        while (t-- > 0) {
            int n = io.nextInt();
            int nim = 0;
            for (int i = 0; i < n; i++) {
                int balls = io.nextInt();
                // i is 0-based, so i odd == stair 2, 4, 6, ...
                if ((i & 1) == 1) nim ^= balls;
            }
            io.println(nim != 0 ? "first" : "second");
        }
        io.flush();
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

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Configuration search | `O(Π(pᵢ+1))` | same | dead past `n = 4` |
| Staircase Nim XOR | `O(Σn)` | `O(1)` | `2·10⁵` reads — AC |

One pass, no array allocated, no arithmetic beyond `^`. All three
sample tests together are 11 integers.

## 7. Gotchas

- **The off-by-one is the whole problem.** The counted stairs are
  `2, 4, 6, …` in 1-based numbering, which is `i = 1, 3, 5, …` in a
  0-based loop. Test it on `n = 2, p = [0, 1]`: one ball on stair 2,
  the first player slides it down and wins, so the answer must be
  `first`. XOR-ing the *odd* stairs gives `0 ⇒ second` and is wrong.
  All three official samples happen to agree under both indexings —
  they will not catch this for you.
- **`pᵢ` can be 0 here**, unlike files 33 and 34 where heaps are `≥ 1`.
  `n = 1`, or all balls already on stair 1, means no moves at all; the
  formula returns `s = 0 ⇒ second`, which is what the statement
  demands. No special case needed — but do not add one that breaks it.
- **`p₁` is never read into the XOR.** It is genuinely irrelevant, not
  "small enough to ignore". Balls on stair 1 are out of the game.
- **You must still consume every value.** Reading only the even stairs
  and skipping the rest desynchronises the whole input stream.
- **XOR, not sum, and `int` is fine.** `pᵢ ≤ 10⁹ < 2³¹` and XOR never
  grows a value. Summing would overflow *and* answer a different
  question (trap 3).
- **One `StringBuilder`, one flush** for `2·10⁵` verdicts (trap 2).

## 8. Interview angle

- The probe is whether you can **find the invariant instead of
  searching**. The sentence they want is "balls at an even distance
  from the absorbing state are free tempo; the game is Nim on the odd
  distances." Getting there by running a tiny brute force and reading
  the pattern is a completely legitimate — and impressive — path.
- The expected follow-up is **"prove the ignored stairs really are
  free"**, and the answer is the mirroring strategy plus the potential
  function `Σ pₖ·(k−1)` that guarantees termination. Candidates who
  only wave at "parity" get pushed here.
- The generalisation is **staircase Nim on a tree**: tokens slide
  toward a root, and the Grundy value is the XOR of the token counts at
  **odd depth**. Same proof, same mirroring. Mentioning it signals you
  understood the mechanism rather than the formula.
- The nastiest follow-up is **"a move may slide balls down several
  stairs at once."** The parity argument collapses — the mirror is no
  longer available — and you are back to computing Grundy numbers.
  Knowing *why* the trick breaks is the senior-level answer.

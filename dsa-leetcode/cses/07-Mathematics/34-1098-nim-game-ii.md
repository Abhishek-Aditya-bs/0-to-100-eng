# 34. Nim Game II

> **CSES 1098** · [Task page](https://cses.fi/problemset/task/1098)
> **Difficulty** ★★★☆☆ · **Pattern** Sprague–Grundy, subtraction game
> **LeetCode cousin** Nim Game (LC 292) — exactly the one-heap case
> **Harness** FastIO required — up to `2·10⁵` answer lines

## 1. The problem

Same as file 33 with one word changed: a move removes **1, 2, or 3**
sticks from one non-empty heap, not any number. Last stick wins.
Report the winner under optimal play.

**Input.** Line 1: `t`. Each test: a line with `n`, then a line with
`n` integers `x₁ … xₙ`.

**Output.** `first` or `second` per test, lower case.

| Quantity | Range |
|---|---|
| `t` (tests) | `1 ≤ t ≤ 2·10⁵` |
| `n` (heaps per test) | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` (heap size) | `1 ≤ xᵢ ≤ 10⁹` |
| sum of all `n` | `≤ 2·10⁵` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:
3
4
5 7 2 5
2
4 1
3
4 4 4

Output:
first
first
second
```

The third test is a trap laid for you. Raw Nim would say
`4 ^ 4 ^ 4 = 4 ≠ 0 ⇒ first`, which is **wrong**. Each heap of 4 is
worth *nothing* here, and three nothings are still nothing.

## 2. What is really being asked

**A heap is no longer worth its size.** That is the entire lesson.
In Nim a heap of `x` can be moved to any smaller size, so it behaves
like "a number `x`". Cap the move at 3 and a heap of 4 becomes a
*dead weight* — whatever you take from it, the opponent takes the rest
of the block of four and the heap returns to a multiple of 4.

**So: replace each heap by its Grundy number, then XOR.** Sprague–
Grundy (stated in file 33 §2) says a sum of independent impartial games
under normal play is a Nim position whose heap sizes are the components'
Grundy numbers. The game here is `n` independent *subtraction games*
with move set `S = {1, 2, 3}`.

**The Grundy number of a subtraction heap is `x mod 4`.** Derived in
§4, not asserted. Once you have it the code is
`nim ^= x & 3`, a one-character diff against file 33.

**Why `mod 4` and not `mod 3`.** The move set has size 3, but the
period is `max(S) + 1 = 4` — the block is "the three things you can
take, plus the zero you cannot". Off-by-one here is the single most
common wrong answer on this problem.

## 3. Brute force

You already know the shape from file 32: build the Grundy table by
`mex`, bottom up, then XOR the values.

```
G[0] = 0
G[x] = mex{ G[x−1], G[x−2], G[x−3] }     (terms with index ≥ 0)
```

Correct, and it is genuinely the right first idea — you must compute
the table before you can see the pattern in it. It just cannot survive
the constraints.

**Cost.** Time `O(max xᵢ)`, space `O(max xᵢ)`.

```
max xᵢ = 10⁹  ⇒  int[10⁹ + 1] = 4 GB
memory limit = 512 MB   ⇒  MLE before it is even slow
```

Shrinking to `byte[]` still needs 1 GB. There is no version of
"tabulate up to `10⁹`" that fits. The table has to be replaced by a
closed form — so build it for `x ≤ 12`, stare at it, and prove what
you see.

## 4. Optimal approach

**Step 1 — run the `mex` by hand for a dozen values.** Each column
lists the Grundy numbers of the three reachable heaps; the bottom row
is the smallest non-negative integer missing from the column.

```
  x        0  1  2  3  4  5  6  7  8  9 10 11 12
  ─────────────────────────────────────────────
  G(x−1)   ·  0  1  2  3  0  1  2  3  0  1  2  3
  G(x−2)   ·  ·  0  1  2  3  0  1  2  3  0  1  2
  G(x−3)   ·  ·  ·  0  1  2  3  0  1  2  3  0  1
  ─────────────────────────────────────────────
  G(x)     0  1  2  3  0  1  2  3  0  1  2  3  0
                       ↑
        first wrap: mex{3, 2, 1} = 0, because 0 is absent
```

**Read it as:** `G(x) = x mod 4`, period 4, starting immediately.

- `mex S` — smallest non-negative integer not in `S`
- `·` — the move does not exist yet (index would go negative)

**Step 2 — prove it by induction.** Suppose `G(y) = y mod 4` for every
`y < x`, and let `r = x mod 4`. The three reachable heaps have Grundy
numbers

```
(x−1) mod 4,  (x−2) mod 4,  (x−3) mod 4
```

Those three residues are pairwise distinct (the gaps 1, 2, 3 are all
non-zero mod 4) and none of them equals `r` for the same reason. Three
distinct residues out of four, none of them `r`, means the set is
exactly `{0,1,2,3} \ {r}`. The smallest missing non-negative integer is
therefore `r` itself, so `G(x) = r`. The base cases `x = 1, 2, 3` are
the first three columns above. ∎

**Step 3 — combine the heaps with XOR and check the samples.**

```
test 1:  5 7 2 5  →  G = 1 3 2 1  →  1^3^2^1 = 1 ≠ 0  ⇒ first
test 2:  4 1      →  G = 0 1      →  0^1     = 1 ≠ 0  ⇒ first
test 3:  4 4 4    →  G = 0 0 0    →  0^0^0   = 0      ⇒ second
```

Test 3 is the whole point: three heaps of 4, each Grundy-zero, sum to
the empty game. Whatever the first player takes from a heap, the second
player takes the remaining `4 − k` from the same heap and restores all
three heaps to multiples of 4.

**Invariant.** The winning player leaves `XOR of (xᵢ mod 4) = 0` after
every move — and because each heap's residue can be driven to any other
residue in one move (you may subtract 1, 2 or 3), the rebalancing move
of file 33 §4(c) is always available.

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
            // Grundy of a {1,2,3}-subtraction heap is x mod 4
            for (int i = 0; i < n; i++) nim ^= io.nextInt() & 3;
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
| Full state search | `O(Π(xᵢ+1))` | same | astronomically dead |
| Grundy table by `mex` | `O(max x)` | `O(max x)` | 4 GB — MLE |
| `x mod 4`, then XOR | `O(Σn)` | `O(1)` | `2·10⁵` ops — AC |

The closed form turns a 4 GB table into a two-instruction expression.
That collapse — tabulate, spot the period, prove it, discard the
table — is the reusable move, not the number 4.

## 7. Gotchas

- **Forgetting `mod 4` still passes two of the three samples.** Tests 1
  and 2 agree with raw Nim by coincidence; only test 3 separates them.
  If you ever "fix" a Nim variant and the samples still pass, check
  whether the samples actually discriminate.
- **`& 3` is safe here, `% 4` is safe here, but they differ on
  negatives.** `xᵢ ≥ 1`, so both work. In a variant with zero or
  negative input, `-5 % 4` is `-1` in Java while `-5 & 3` is `3`.
  Prefer `& 3` when the value is known non-negative.
- **The period is `max(S) + 1`, not `|S|`.** For `S = {1,…,k}` the
  Grundy number is `x mod (k+1)`. For a non-contiguous set such as
  `S = {1,3,4}` (file 32) the period is not `max(S)+1` at all — it is
  `7`, with Grundy cycle `0 1 0 1 2 3 2`. Only contiguous `S` gives the
  tidy formula.
- **XOR the Grundy values, never add them.** `0 + 0 + 0` happens to be
  `0` too, but `1 + 1 = 2 ≠ 0` while `1 ^ 1 = 0`, and the second is the
  one that means "these two heaps cancel".
- **One `StringBuilder`, one flush** (trap 2). Up to `2·10⁵` verdicts.
- **A single heap reduces to LC 292**: `x % 4 == 0` is a loss, which is
  the same statement as `G(x) = 0`.

## 8. Interview angle

- The probe is whether you **recognise that the heap size is not the
  Grundy number** once moves are restricted. Saying "Sprague–Grundy:
  compute `G` per heap, XOR them" before touching code is the answer
  they are listening for.
- The expected follow-up is **"what if the move set is arbitrary?"**
  Answer: the Grundy sequence of any finite subtraction game is
  eventually periodic, because `G(x)` depends only on the previous
  `max(S)` values — a finite window, so some window must repeat. Find
  the period by tabulating a few thousand terms and detecting a repeat.
- The harder follow-up is **"the heaps are not independent"** — at that
  point Sprague–Grundy stops applying and you need a bespoke argument.
  File 37 is exactly that game, and it is worth naming the boundary out
  loud: Grundy decomposition needs the components to be moved in
  *isolation*, one per turn.
- Transfers to LC 292, LC 1025 (Divisor Game) and LC 1510 (Stone Game
  IV); the periodicity argument itself is the same pigeonhole you use
  for cycle detection in LC 202 (Happy Number).

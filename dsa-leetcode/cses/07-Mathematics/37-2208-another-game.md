# 37. Another Game

> **CSES 2208** · [Task page](https://cses.fi/problemset/task/2208)
> **Difficulty** ★★★☆☆ · **Pattern** Parity invariant, mirroring strategy
> **LeetCode cousin** none — pure CP
> **Harness** FastIO required — up to `2·10⁵` answer lines

## 1. The problem

There are `n` heaps of coins. A move **selects some of the non-empty
heaps** — any non-empty subset — and removes **exactly one coin from
each selected heap**. The player who removes the last coin wins. Report
the winner under optimal play.

**Input.** Line 1: `t`. Each test: a line with `n`, then a line with
`n` integers `x₁ … xₙ`.

**Output.** `first` or `second` per test, lower case.

| Quantity | Range |
|---|---|
| `t` (tests) | `1 ≤ t ≤ 2·10⁵` |
| `n` (heaps per test) | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` (coins in a heap) | `1 ≤ xᵢ ≤ 10⁹` |
| sum of all `n` | `≤ 2·10⁵` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:
3
3
1 2 3
2
2 2
4
5 5 4 5

Output:
first
second
first
```

Look hard at test 1. `1 XOR 2 XOR 3 = 0`, so every reflex trained by
files 33–35 screams `second` — and the expected answer is `first`.
The sample is a trap, deliberately placed first.

## 2. What is really being asked

**Sprague–Grundy does not apply, and that is the lesson.** The XOR
decomposition needs the heaps to be *independent components*, each move
touching exactly one of them. Here a single move reaches into many
heaps at once. The heaps are not a sum of games; they are one game.

**To be precise about what breaks.** The theory still assigns *the
whole position* a Grundy number — every finite impartial game has one.
What fails is the shortcut `G(position) = G(x₁) ^ … ^ G(xₙ)`. That
identity is a theorem about *disjunctive sums*, and this is not one.

**So fall back to the primitive method: find the invariant.** Guess the
set of losing positions from small cases, then prove three things —
it contains the terminal position, you cannot stay inside it, and you
can always get back into it. That is the same skeleton as Bouton's
proof in file 33 §4, applied to a different invariant.

**The invariant here is parity, and only parity.** A heap of `10⁹` and
a heap of `2` are interchangeable. The constraint `xᵢ ≤ 10⁹` is pure
decoration: the answer depends on `xᵢ & 1` and nothing else.

## 3. Brute force

Memoise over the whole configuration. From a state, enumerate every
non-empty subset of the non-empty heaps, decrement each member, recurse.

**Cost.** Time `O(Π(xᵢ+1) · 2ⁿ)`, space `O(Π(xᵢ+1))`.

```
n = 2·10⁵ heaps  ⇒  2ⁿ moves from a single state
2^(2·10⁵) is beyond astronomical; even n = 30 gives 10⁹ subsets
```

Run it small, though — two heaps, sizes 0…4, `L` marking a loss for the
player to move:

```
          b = 0  1  2  3  4
     a = 0    L  W  L  W  L
         1    W  W  W  W  W
         2    L  W  L  W  L
         3    W  W  W  W  W
         4    L  W  L  W  L
```

The `L`s form a lattice, not a diagonal: **both heaps even**. Compare
file 33's table, where the `L`s sat on `a = b`. Different game,
different invariant — and the picture tells you so in one glance.

## 4. Optimal approach

**Step 1 — the claim.** *The player to move loses exactly when every
heap has an even number of coins* (zero counts as even).

**Step 2 — the winning move, drawn.** From test 3:

```
  heap        5     5     4     5
  parity     odd   odd  even   odd
  ───────────────────────────────────
  select the odd heaps, one coin from each  ↓
  heap        4     4     4     4
  parity     even  even  even  even    ← handed to the opponent
```

**Read it as:** the odd heaps are exactly the ones out of balance, and
one move fixes all of them simultaneously because a move may select any
subset.

**Step 3 — the proof, four facts.**

**(a) Terminal.** No move exists only when every heap is empty, and `0`
is even. So the terminal position is inside the claimed losing set, and
its mover has indeed lost.

**(b) From all-even you must leave it.** A move selects a **non-empty**
set `S` — the statement says "selects some of the non-empty heaps", and
removing from nothing is not a move. Every heap in `S` was even and
becomes odd. Since `S ≠ ∅`, at least one odd heap now exists.

**(c) From "some heap is odd" you can return.** Let `S` be the set of
odd heaps. Every odd heap has `xᵢ ≥ 1`, so it is non-empty and legally
selectable. Remove one coin from each member of `S`: every heap in `S`
becomes even, every heap outside `S` was already even. All even again.

**(d) The game ends.** Every move removes `|S| ≥ 1` coins, so the total
coin count strictly decreases. No infinite play, so the induction in
(a)–(c) is well founded. ∎

**Step 4 — the mirror, which is what (b) and (c) really say.**

```
  you leave         all heaps even
  opponent picks    some non-empty set S, one coin from each
                    → the heaps of S are now exactly the odd ones
  you reply         pick that same set S again
                    → all even, and 2·|S| coins have gone
  ──────────────────────────────────────────────────────────
  the opponent eventually faces all-zero, cannot move,
  and the last coin was taken by you
```

**Step 5 — check every sample.**

```
  1 2 3      parities  odd even odd   → an odd heap exists  ⇒ first
  2 2        parities  even even      → all even            ⇒ second
  5 5 4 5    parities  odd odd even odd                     ⇒ first
```

And the Nim reflex, side by side, to fix the contrast in memory:

```
  test 1:  nim-sum 1^2^3 = 0  → Nim would say "second"   WRONG
           parity test: 1 and 3 are odd → "first"        RIGHT
```

**Invariant.** After each of the winning player's moves, every heap
holds an even number of coins, and the total coin count has strictly
decreased.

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
            int odd = 0;
            // only bit 0 matters; the 10^9 bound is a red herring
            for (int i = 0; i < n; i++) odd |= io.nextInt() & 1;
            io.println(odd != 0 ? "first" : "second");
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
| Subset-move search | `O(Π(xᵢ+1)·2ⁿ)` | huge | dead past `n = 20` |
| Parity scan | `O(Σn)` | `O(1)` | `2·10⁵` reads — AC |

One `&` and one `|` per input integer. As in file 33, the only
realistic way to fail is `Scanner` plus `println` in the loop.

## 7. Gotchas

- **Do not XOR.** The very first sample exists to catch it:
  `1 ^ 2 ^ 3 = 0` would print `second`, and the answer is `first`. If
  your Nim habit fires here, the habit is the bug.
- **"Some of the non-empty heaps" means at least one.** Passing is not
  a move. If it were, the mirroring argument in §4 would collapse and
  so would the game's finiteness.
- **Only bit 0 matters.** `odd |= x & 1`. Do not sum the heaps (`2·10¹⁴`
  overflows `int`, trap 3) and do not sort, hash or otherwise process
  values you are about to throw away.
- **Consume every integer of every test.** Breaking out of the heap
  loop as soon as an odd heap appears leaves the rest of that test's
  numbers in the stream, and the next `nextInt()` reads a coin count as
  if it were `n`.
- **`second` is reachable even though `xᵢ ≥ 1`.** There is always a
  legal first move; that does not make the first player a winner. Test
  2 is the case in point.
- **One `StringBuilder`, one flush** for `2·10⁵` verdicts (trap 2).

## 8. Interview angle

- The probe is whether you can **tell when Sprague–Grundy stops
  applying**. The sentence that earns the round: "a move touches several
  heaps, so this is not a disjunctive sum and the XOR rule does not
  hold — I need to find the P-positions directly." Candidates who XOR by
  reflex fail on the first sample and often do not understand why.
- The method they want to see is the general one: **tabulate small
  cases, guess the invariant, then prove terminal / closure /
  reachability / termination.** That four-step template solves every
  combinatorial game you have not seen before, and it is the real
  takeaway of files 33–37.
- The natural follow-up is **Moore's Nim**: a move removes any positive
  number of coins from **at most `k`** heaps. The losing positions are
  those where, writing the heaps in binary, **every bit column sums to
  `0 mod (k+1)`**. Ordinary Nim is `k = 1`, where "sum ≡ 0 mod 2" is
  exactly XOR — a satisfying generalisation to be able to quote.
- The sharper follow-up is the **misère version** (last coin loses).
  The answer is no longer a simple flip: from small cases the mover
  loses exactly when there is **one non-empty heap of odd size**, or
  **two or more non-empty heaps, all even**. Deriving that on the spot
  is the difference between knowing a formula and owning the method.

# 33. Nim Game I

> **CSES 1730** · [Task page](https://cses.fi/problemset/task/1730)
> **Difficulty** ★★★☆☆ · **Pattern** Bouton's theorem — XOR of heap sizes
> **LeetCode cousin** Nim Game (LC 292) — the one-heap, take-1-to-3 case
> **Harness** FastIO required — up to `2·10⁵` answer lines

## 1. The problem

There are `n` heaps of sticks. Players alternate. A move picks one
non-empty heap and removes **any** positive number of sticks from it.
Whoever removes the last stick wins. Say who wins with optimal play.

**Input.** Line 1: `t`, the number of tests. Each test: a line with
`n`, then a line with `n` integers `x₁ … xₙ`.

**Output.** For each test, `first` or `second` — lower case, one per
line.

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
3 5 6

Output:
first
first
second
```

The third test is the giveaway: `3 XOR 5 XOR 6 = 0`, and a zero
XOR is exactly the condition under which the player to move loses.

## 2. What is really being asked

**This is *the* Nim, and the answer is one line of code.** The whole
task is: do you know Bouton's theorem, and can you justify it rather
than quote it. The implementation is a fold with `^`.

**The mental model is a bit-column parity check.** Write the heap
sizes in binary, stacked. The XOR of the heaps is just the column-wise
parity. A position is losing for the mover precisely when **every bit
column has an even number of ones** — a perfectly balanced position
that any move must unbalance.

**"Last stick wins" is load-bearing.** That is *normal play*. The
opposite convention — last stick *loses* — is **misère** Nim and has a
genuinely different answer. Read that sentence in the statement before
you write `^`; file 34 and the misère variant are a favourite way to
punish pattern-matching.

**Sprague–Grundy, stated once for files 33–37.** Every finite impartial
game under normal play is equivalent to a single Nim heap whose size is
the position's *Grundy number*
`G = mex{ G(next) }`, and the Grundy number of several independent
games played side by side is the **XOR** of their Grundy numbers. For
Nim itself, a heap of `x` has `G = x`, which is why plain XOR is the
answer here. Every later file in this run is that theorem with a
different `G`.

- `mex S` — the *minimum excludant*: the smallest non-negative integer
  that is **not** in the set `S`. `mex{0,1,3} = 2`, `mex{} = 0`.

## 3. Brute force

Memoise the game over full positions. The state is the multiset of
heap sizes; `win(state)` is true if some legal move reaches a state
with `win = false`.

**Cost.** Time and space `O(Π (xᵢ + 1))`.

```
n = 2·10⁵ heaps, each up to 10⁹
states = (10⁹)^(2·10⁵) = 10^(1 800 000)
```

That is not a big number, it is a number with 1.8 million digits. Even
two heaps of `10⁹` gives `10¹⁸` states.

But the brute force is not useless — **run it small and read the
table.** Two heaps, sizes 0…4, `L` marking positions losing for the
player to move:

```
          b = 0  1  2  3  4
     a = 0    L  W  W  W  W
         1    W  L  W  W  W
         2    W  W  L  W  W
         3    W  W  W  L  W
         4    W  W  W  W  L
```

The `L`s sit exactly on `a = b`, i.e. on `a XOR b = 0`. Extend to three
heaps and `(1,2,3)`, `(1,4,5)`, `(2,4,6)` come out `L` — all XOR to
zero. That is the conjecture; §4 proves it.

## 4. Optimal approach

**Step 1 — define the nim-sum and look at it as columns.** For the
first sample test, heaps `5, 7, 2, 5`:

```
            bit   3 2 1 0    value
  heap A          0 1 0 1  =  5
  heap B          0 1 1 1  =  7
  heap C          0 0 1 0  =  2
  heap D          0 1 0 1  =  5
  ───────────────────────────────
  column parity   0 1 0 1  =  5   ← nim-sum s
                    ↑   ↑
                 odd count in these two columns
```

**Read it as:** the nim-sum `s = x₁ ^ x₂ ^ … ^ xₙ` is the vector of
column parities. `s = 0` means every column is balanced.

**Step 2 — Bouton's theorem.** *The player to move loses exactly when
`s = 0`.* Three facts prove it.

**(a) The terminal position has `s = 0`.** All heaps empty, no move
available, the mover has already lost. So the claim is consistent at
the bottom.

**(b) From `s = 0`, every move produces `s' ≠ 0`.** A move changes one
heap from `x` to some `x' < x` and leaves the rest alone, so

```
s' = s ^ x ^ x' = 0 ^ x ^ x' = x ^ x'
```

and `x ≠ x'` forces `x ^ x' ≠ 0`. You cannot stay balanced.

**(c) From `s ≠ 0`, some move produces `s' = 0`.** Let `h` be the
position of the **highest set bit** of `s`. Column `h` has odd parity,
so at least one heap `x` has bit `h` set. Put

```
x' = x ^ s        (then remove x − x' sticks from that heap)
```

`x' < x`, because XOR-ing with `s` clears bit `h` of `x` and touches
no higher bit — `s` has none. The move is therefore legal, and

```
s' = s ^ x ^ x' = s ^ x ^ (x ^ s) = 0
```

**Read it as:** from any unbalanced position you can always rebalance
in one move, and from a balanced one you never can. So `s = 0` is a
loss and `s ≠ 0` is a win.

**Step 3 — do it on the sample, and name the actual move.**

```
s = 5 ^ 7 ^ 2 ^ 5 = 5          (heaps 5, 7, 2, 5)
highest set bit of 5 = bit 2   (the 4s column)
heap A = 5 = 0101 has bit 2 set
x' = 5 ^ 5 = 0   ⇒  take all 5 sticks from heap A
new heaps 0, 7, 2, 5  →  7 ^ 2 ^ 5 = 0   ✓ balanced
```

Note heap B (`7`) also has bit 2 set; `7 ^ 5 = 2`, so "leave 2 in heap
B" works too. Winning moves are often not unique.

**Invariant.** The winning player hands the opponent `s = 0` after
**every** one of their moves. Since the total number of sticks strictly
decreases, the opponent eventually receives the empty, balanced
position and loses.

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
            for (int i = 0; i < n; i++) nim ^= io.nextInt();
            io.println(nim != 0 ? "first" : "second");
        }
        io.flush();          // one syscall for up to 2e5 lines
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
| Memoised state search | `O(Π(xᵢ+1))` | same | `10^1800000` — dead |
| Bouton XOR | `O(Σn)` | `O(1)` | `2·10⁵` XORs — AC |

Total work across all tests is one pass over the `≤ 2·10⁵` input
integers. The bottleneck is parsing, not thinking — which is exactly
why `Scanner` (trap 1) is the only realistic way to fail this task.

## 7. Gotchas

- **Read "who takes the last stick wins" before you type `^`.** That
  clause selects normal play. Under **misère** Nim (last stick loses)
  the rule changes: if every heap has size 1 the verdict flips, so the
  answer is `first` iff (`s ≠ 0` and some heap `≥ 2`) or (`s = 0` and
  all heaps are 1). Same problem statement minus one word.
- **`println` inside the test loop is a TLE** (trap 2). `2·10⁵` lines
  through `System.out.println` is `2·10⁵` syscalls; accumulate in one
  `StringBuilder` and flush once.
- **Lower case, exactly `first` / `second`.** No capital `F`, no
  quotes, no `"Player 1"`.
- **`int` is correct for the XOR, `long` would be wrong-headed.**
  `xᵢ ≤ 10⁹ < 2³¹`, and XOR never grows a value — there is no overflow
  to fear. But never replace `^` with `+`: the sum of `2·10⁵` heaps of
  `10⁹` is `2·10¹⁴` and also answers a different question.
- **Consume every heap of every test.** If you short-circuit the loop
  the moment `nim != 0`, the unread integers of that test become the
  next test's `n` and everything after is garbage.
- **A single heap is always a first-player win** (`xᵢ ≥ 1`, so
  `s ≠ 0`). Useful smoke test, and a reminder that `n = 1` is legal.

## 8. Interview angle

- The probe is **"why XOR?"** Reciting "nim-sum" gets you nothing.
  Walking the two lemmas — you cannot stay balanced, you can always
  rebalance — is the answer, and it takes ninety seconds.
- The standard follow-up is **"give me the winning move, not just the
  winner."** `x' = x ^ s` on any heap whose highest-`s`-bit is set.
  Candidates who only memorised the verdict stall here.
- The next follow-up is **misère Nim**, then **Sprague–Grundy** for
  games that are not Nim at all — "compute each component's Grundy
  number by `mex`, XOR them". Files 34–37 walk that ladder: restricted
  moves, a positional twist, a splitting game, and a game where the
  heaps are not independent at all.
- Transfers to LC 292 (Nim Game), LC 1025 (Divisor Game) and LC 1510
  (Stone Game IV) — all decided by the same `W`/`L` induction, with Nim
  being the one case where the induction collapses into a formula.

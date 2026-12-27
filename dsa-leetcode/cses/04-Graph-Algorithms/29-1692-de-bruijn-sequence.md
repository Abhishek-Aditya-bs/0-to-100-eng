# 29. De Bruijn Sequence

> **CSES 1692** · [Task page](https://cses.fi/problemset/task/1692)
> **Difficulty** ★★★★★ · **Pattern** De Bruijn graph + Euler circuit
> **LeetCode cousin** Cracking the Safe (LC 753) — identical problem
> with a `k`-symbol alphabet instead of bits
> **Harness** BufferedReader is fine

---

## 1. The problem

Build a bit string of **minimum length** that contains every possible
bit string of length `n` as a substring.

**Input.** One integer `n`.

**Output.** One minimum-length bit string with that property. Any valid
answer is accepted.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 15` |
| Answer length | `2ⁿ + n − 1` ≤ `32 782` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
2

Output
00110
```

The four windows of width 2 in `00110` are `00`, `01`, `11`, `10` —
all `2² = 4` possibilities, in a string of length `5 = 2² + 2 − 1`.
The code below prints exactly this. Other answers such as `01100`
are equally valid; CSES judges with a checker.

---

## 2. What is really being asked

**First pin down the minimum length, because it tells you the shape of
the answer.** A string of length `L` has exactly `L − n + 1` windows
of width `n`. To cover all `2ⁿ` distinct windows you need
`L − n + 1 ≥ 2ⁿ`, so `L ≥ 2ⁿ + n − 1`.

```
L − n + 1  ≥  2ⁿ      ⇒      L  ≥  2ⁿ + n − 1
n = 2   ⇒  L ≥ 5          n = 15  ⇒  L ≥ 32 782
```

**Read it as:** each character past the first `n − 1` contributes
exactly one window, so a minimum-length answer is one where **every
window is different** — no repeats allowed, anywhere.

- `L` — the length of the string you print
- `L − n + 1` — how many width-`n` windows it contains
- `2ⁿ` — how many distinct width-`n` bit strings exist

**So the task is: order all `2ⁿ` bit strings so consecutive ones
overlap in `n − 1` characters.** That is a Hamiltonian path over `2ⁿ`
nodes — and Hamiltonian path is NP-hard, which is the wrong place to
land.

**The rescue is to demote the objects from nodes to edges.** Let the
*nodes* be the `2ⁿ⁻¹` bit strings of length `n − 1`, and let each
length-`n` string be an **edge** from its first `n − 1` bits to its
last `n − 1` bits. "Visit every length-`n` string once" becomes "use
every edge once" — an Eulerian circuit, which is linear.

---

## 3. Brute force

**The honest first idea: generate and test.** Enumerate every bit
string of length `2ⁿ + n − 1` and check whether its windows cover all
`2ⁿ` possibilities.

**Cost.** Time `O(2^(2ⁿ+n−1) · 2ⁿ)`, space `O(2ⁿ)`.

```
n = 3   ⇒  strings of length 10   ⇒  2¹⁰ = 1 024   (fine)
n = 5   ⇒  strings of length 36   ⇒  2³⁶ ≈ 7·10¹⁰  (~12 min)
n = 15  ⇒  2³²⁷⁸², a number with about 9 870 digits
```

**Read it as:** the search space is exponential in the *answer length*,
which is itself exponential in `n` — a double exponential, dead at
single-digit `n`.

- `2ⁿ + n − 1` — the length each candidate must have
- the trailing `2ⁿ` — the cost of checking one candidate

**The smarter-looking attempt is still exponential: search for the
Hamiltonian path directly.** Make each of the `2ⁿ` length-`n` strings
a node, join `u → v` when `u`'s last `n − 1` bits equal `v`'s first
`n − 1`, and backtrack for a path through all nodes. It is correct,
and at `n = 15` it is a Hamiltonian path over `32 768` nodes — a
problem nobody solves in general. **Recognising that you have built
the NP-hard formulation of an easy problem is the whole exercise
here.**

---

## 4. Optimal approach

Put the length-`n` strings on the **edges**, not the nodes. Then every
node has in-degree 2 and out-degree 2, an Euler circuit always exists,
and Hierholzer produces it in time linear in `2ⁿ`.

```
  n = 2      nodes = 1-bit strings    edges = 2-bit strings

            ┌── 00 ──┐               ┌── 11 ──┐
            │        ▼               │        ▼
            └────── (0) ──── 01 ────► (1) ────┘
                     ▲                 │
                     └────── 10 ───────┘

  Euler circuit from (0):   00 → 01 → 11 → 10 → back at (0)
  print the start node, then one bit per edge (its last bit)

            "0"   +   0 1 1 0    =    00110
```

**Read it as:** walking an edge slides the window one place right, so
the circuit's edge labels, tacked onto the start node, spell a string
whose every window is a distinct length-`n` value.

- node `u` — an `(n − 1)`-bit integer, the current window prefix
- edge label `b` — the next bit appended to the string
- `(0)`, `(1)` — the two nodes when `n = 2`

**The one line of arithmetic that encodes all of it.**

```
  next(u, b) = ((u << 1) | b) & (2ⁿ⁻¹ − 1)
```

**Read it as:** shift the window left to make room, drop in the new
bit `b`, and mask off the bit that fell out of the left end.

- `u << 1` — make room for the incoming bit
- `| b` — the new rightmost bit
- `& (2ⁿ⁻¹ − 1)` — discard the oldest bit, keeping width `n − 1`

**Steps.**

1. Let `nodes = 2ⁿ⁻¹`, `mask = nodes − 1`, `edges = 2ⁿ`.
2. Keep `it[u] ∈ {0, 1, 2}`, the next unused label out of `u`.
3. Run iterative Hierholzer from node `0`, pushing `next(u, b)` and
   remembering the label `b` that entered each stack slot.
4. When a node has both labels spent, pop it and **emit the label
   that entered it**.
5. Print `n − 1` zeros (the start node), then the emitted labels in
   reverse order.

**Invariant.** The emitted list, read backwards and prefixed by the
start node's bits, is a walk whose every width-`n` window is a
distinct length-`n` bit string.

**Why an Euler circuit always exists here — there is no `IMPOSSIBLE`.**
Every node has out-degree 2 by construction (`b = 0` or `b = 1`), and
in-degree 2 as well: the predecessors of `u` are `u >> 1` and
`(u >> 1) | 2ⁿ⁻²`. Equal in- and out-degree at every node plus
connectivity gives a circuit, and the graph is connected because from
any node you reach any other in at most `n − 1` shifts — just feed in
the target's bits one at a time. So unlike Mail Delivery, this graph
never fails the test.

**Why the label is emitted on the pop, not on the push.** Emitting
during the descent prints the order you *tried* edges, which is not an
Euler circuit — the greedy walk strands itself and the stranded piece
must be spliced in later. Popping is the splice, exactly as in
problem 28; reversing at the end undoes the emission order.

**Why this is iterative and not recursive.** At `n = 15` the circuit
has `2ⁿ = 32 768` edges, so the natural recursive Hierholzer nests
`32 769` frames. At roughly 100 bytes per frame that is about 3 MB
against the JVM's `~512 kB` default stack — `StackOverflowError`,
reported by CSES as a runtime error. The explicit `int[]` stacks below
avoid it outright; the toolkit's
`new Thread(null, Main::solve, "main", 1 << 26)` is the alternative,
but two arrays are less machinery. Toolkit trap 5.

**Why `BufferedReader` and not `FastIO` here.** The input is a single
integer and the output is at most `32 782` characters — about 33 kB in
one `print`. There is no `2·10⁵`-line loop to optimise, so the
`DataInputStream` harness would be pure ceremony. This is the case
`00-Java-Toolkit.md` §3.1 carves out.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());
        int nodes = 1 << (n - 1);        // (n-1)-bit windows
        int mask = nodes - 1;
        int edges = 1 << n;              // n-bit strings
        byte[] it = new byte[nodes];     // next unused label: 0,1,2
        int[] stkNode = new int[edges + 2];
        int[] stkLab = new int[edges + 2];
        byte[] out = new byte[edges];
        int top = 0, oc = 0;
        stkNode[top] = 0;
        stkLab[top++] = -1;              // root has no entering edge
        while (top > 0) {
            int u = stkNode[top - 1];
            if (it[u] < 2) {
                int b = it[u]++;         // take label b out of u
                stkNode[top] = ((u << 1) | b) & mask;
                stkLab[top++] = b;
            } else {
                top--;                   // u is spent: emit and pop
                if (stkLab[top] >= 0) out[oc++] = (byte) stkLab[top];
            }
        }
        StringBuilder sb = new StringBuilder(edges + n);
        for (int i = 0; i < n - 1; i++) sb.append('0');
        for (int i = oc - 1; i >= 0; i--) {
            sb.append((char) ('0' + out[i]));
        }
        System.out.println(sb);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = 15 |
|---|---|---|---|
| Try every string | `O(2^(2ⁿ+n))` | `O(2ⁿ)` | ~9 870 digits |
| Hamiltonian search | NP-hard | `O(2ⁿ)` | 32 768 nodes — dead |
| Euler on De Bruijn | `O(2ⁿ)` | `O(2ⁿ)` | `3·10⁴` — instant |

Memory: two `int[32 770]` stacks plus two small byte arrays — under
300 kB. The answer itself is `32 782` characters.

---

## 7. Gotchas

- **`n = 1` is not a special case, but it looks like one.** Then
  `nodes = 1`, `mask = 0`, and both edges are self-loops on the empty
  string. The formula still works and prints `01`; adding an `if` for
  it is how people break it.
- **Prefix `n − 1` zeros, not `n`.** The walk starts at node `0`,
  which *is* `n − 1` zero bits; the first edge label supplies the
  `n`-th character. An extra zero makes the answer one over the
  minimum and the checker rejects it.
- **Emit on the pop and reverse at the end.** Recording labels as you
  descend produces the order edges were attempted, not a circuit. This
  is the same splice rule as Mail Delivery (problem 28).
- **Size the stacks by `2ⁿ`, not `2ⁿ⁻¹`.** The walk is as long as the
  edge count. Sizing by the node count throws
  `ArrayIndexOutOfBoundsException` at `n ≥ 2`.
- **`it[u]++` on a `byte[]` is legal Java.** Compound assignment does
  the implicit narrowing cast, so `int b = it[u]++;` reads the old
  value and stores `old + 1`. Use `byte[]` here to keep the array in
  L1 cache; at this size it is taste, not necessity.
- **There is no `IMPOSSIBLE` branch.** Every De Bruijn graph is
  Eulerian. If your code has one, it is dead code hiding a bug.

---

## 8. Interview angle

- **The probe is the nodes-to-edges demotion.** State it as: "putting
  the `n`-strings on nodes gives me a Hamiltonian path, which is
  NP-hard; putting them on edges over the `(n−1)`-strings gives me an
  Eulerian circuit, which is linear." That single reframe is the
  entire problem and it generalises far beyond this task.
- **Expect "prove `2ⁿ + n − 1` is optimal."** Counting windows:
  `L − n + 1 ≥ 2ⁿ`. One line, and it also tells you the answer has no
  repeated window — which is why the Euler formulation is exact rather
  than approximate.
- **Expect "now do it for `k` symbols."** That is LC 753 (Cracking the
  Safe) verbatim: out-degree becomes `k`, the transition becomes
  `next(u, b) = (u · k + b) mod kⁿ⁻¹`, and the answer length becomes
  `kⁿ + n − 1`. Nothing else changes.
- **Transfers to** genome assembly (contigs are Eulerian paths over a
  k-mer De Bruijn graph), PIN-pad and rotary-encoder brute-forcing,
  and any "shortest string covering all patterns" question.

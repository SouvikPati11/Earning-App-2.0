# Ludo Game Rules & Architecture

BCP Arena embeds a complete interactive 15×15 **Ludo Arena** built with `LudoEngine.kt` and `LudoBoardCanvas.kt`.

## Modes
- **Online Multiplayer Rooms** (`/ludo_rooms`): Public lobby matchmaking or Private rooms joined via 6-character invite code (`2 Players`, `3 Players`, `4 Players`).
- **Local Free-Play Practice vs AI Bots**: Clearly labeled offline practice mode in `MainViewModel` allowing instant 2P/3P/4P play against bots (`Emerald Bot`, `Gold Bot`, `Azure Bot`) with zero wallet debits or credits.

## Core Rules (`LudoEngine.kt`)
- **Board Encoding**: Each player has 4 tokens encoded as steps: `-1` (Yard), `0..50` (52-square clockwise outer ring), `51..55` (colored safe home stretch), `56` (Home Goal).
- **Deploying Tokens**: Rolling a `6` allows moving a token from the Yard (`-1`) onto the player's Start tile (`0`).
- **Safe Star Squares**: Global outer indices `{0, 8, 13, 21, 26, 34, 39, 47}` (each player's start square + star tiles) are protected from captures.
- **Captures**: Landing on an opponent token on a non-safe outer tile sends the opponent's token back to Yard (`-1`) and awards an extra turn when `extraTurnOnCapture` is enabled.
- **Three Consecutive Sixes**: Rolling three `6`s in a row forfeits the turn and resets the consecutive-six counter.
- **Exact Home Finish**: Tokens require an exact roll to land on step `56`. Moving a token into `56` grants an extra turn unless the player just moved their 4th token to win.
- **Admin Controls**: Admins configure `freePlayEnabled`, `entryFeesEnabled`, default entry fees, win rewards, and extra-turn toggles via **Admin Panel → Config → Ludo Arena Rules**.

#!/usr/bin/env python3
"""Boot candidate in new loopback-only Fabric worlds. Optional private Xvfb clients."""
import argparse
import importlib.util
import json
import sqlite3
import os
from pathlib import Path
import secrets
import shutil
import socket
import sys
import subprocess as sp
import tempfile
import time

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("candidate", type=Path)
parser.add_argument("runtime", type=Path, help="Disposable Fabric server runtime with classpath.txt")
parser.add_argument("mods", type=Path, help="Read-only source mod JAR directory")
parser.add_argument("--client-helper", type=Path, help="Existing offline client launcher with client_command")
parser.add_argument("--case", choices=("without", "minimal", "complements", "safari", "instances", "field"), action="append")
parser.add_argument("--protected-jar", type=Path, action="append", default=[])
parser.add_argument("--field-client-jar", action="append", type=Path, default=[],
                    help="Explicit client dependencies for a live single-player field test")
parser.add_argument("--field-config", type=Path, help="Use the public candidate and all protection providers in a disposable server")
parser.add_argument("--safari-jar", type=Path, help="Unmodified BigBangSafari 0.1.0 for the native perimeter case")
parser.add_argument("--instances-jars", nargs=2, type=Path, metavar=("API", "EXAMPLE"),
                    help="Unmodified Big Bang Instances 1.0.0 and its example mod")
parser.add_argument("--capture-only", action="store_true")
parser.add_argument("--species", default="bidoof", help="Registered species ID, e.g. pikachu or pack:species")
parser.add_argument("--properties", default="", help="Additional native spawn properties, e.g. shiny=yes")
parser.add_argument("--cross", action="store_true", help="Two clients alternate research and PC capture")
parser.add_argument("--expansion", action="store_true", help="Run native skills fixture on a field-lab jar")
parser.add_argument("--natural", action="store_true")
parser.add_argument("--battle", action="store_true", help="Enable and exercise experimental wild battle XP")
parser.add_argument("--battle-only", action="store_true")
parser.add_argument("--ball-battle", action="store_true", help="Capture in wild battle and require zero trainer XP")
parser.add_argument("--benefits", action="store_true")
parser.add_argument("--water-route", action="store_true", help="Query the native Magikarp habitat after the first scan")
parser.add_argument("--pulse", action="store_true")
parser.add_argument("--effects-only", action="store_true")
parser.add_argument("--display-base", type=int, default=641)
args = parser.parse_args()
if args.field_client_jar and not (args.case == ["field"] and args.natural and args.capture_only
                                  and args.client_helper and not args.battle and not args.pulse):
    parser.error("Live field test requires just --case field, --client-helper and --natural --capture-only")
if args.case and "field" in args.case and not (args.field_config and args.protected_jar):
    parser.error("The field case requires --field-config and a --protected-jar per provider and dependency")
if args.expansion and (not args.client_helper or args.case != ["minimal"] or args.natural):
    parser.error("--expansion requires just --case minimal and a client helper")
if args.cross and (not args.natural or args.capture_only or args.battle or args.benefits or args.pulse):
    parser.error("--cross needs two clients and --natural without battle or effects")
if not __import__("re").fullmatch(r"(?:[a-z0-9_.-]+:)?[a-z0-9_.-]+", args.species):
    parser.error("invalid species id")
species_id = args.species if ":" in args.species else "cobblemon:" + args.species
cross_species = [species_id, "cobblemon:pikachu" if species_id != "cobblemon:pikachu" else "cobblemon:eevee"]
assert 600 <= args.display_base <= 900
assert not args.battle_only or args.battle and args.natural
if args.water_route and (not args.benefits or args.battle_only or args.species in ("magikarp", "cobblemon:magikarp")):
    parser.error("Use --water-route with --benefits and scan a species other than Magikarp")
if args.ball_battle and (not args.battle_only or args.benefits):
    parser.error("--ball-battle requires --natural --battle --battle-only without --benefits")
if args.case and "safari" in args.case and not (args.safari_jar and args.client_helper):
    parser.error("The safari case requires --safari-jar and --client-helper")
if args.case and "instances" in args.case and not (args.instances_jars and args.client_helper):
    parser.error("The instances case requires --instances-jars and --client-helper")
sys.dont_write_bytecode = True
assert socket.if_nameindex() == [(1, "lo")], "Run inside a fresh network namespace"
lab = Path(tempfile.mkdtemp(prefix="bbs-pokemon-lab-"))
print("Lab", lab, flush=True)
env = {key: os.environ[key] for key in ("PATH", "JAVA_HOME", "LANG") if key in os.environ}
env.update(HOME=str(lab))
source = args.mods.resolve()
api = "fabric-api-0.116.19-1.21.1.jar"
core = [api, "Cobblemon-fabric-1.8.4+1.21.1.jar"]
cloth = next((jar for jar in ("cloth-config-15.0.166-fabric.jar", "cloth-config-15.0.140-fabric.jar")
              if (source / jar).is_file()), "cloth-config-15.0.166-fabric.jar")
complements = ["Cobbreeding-fabric-2.4.1.jar", "architectury-13.0.12-fabric.jar",
               cloth, "rctapi-fabric-1.21.1-0.16.2-beta.jar",
               "rctmod-fabric-1.21.1-0.19.2-beta.jar", "ForgeConfigAPIPort-v21.1.6-1.21.1-Fabric.jar"]

def wait_log(process, where, text, limit=120):
    until = time.monotonic() + limit
    while time.monotonic() < until:
        if text in where.read_text(errors="replace"):
            return
        if process.poll() is not None:
            raise RuntimeError(f"Process exited {process.returncode}: {where}")
        time.sleep(.3)
    raise TimeoutError(f"Missing {text}: {where}")

def command(process, text):
    process.stdin.write(text + "\n")
    process.stdin.flush()

def stop_child(proc):
    if proc.poll() is None:
        proc.terminate()
        try:
            proc.wait(timeout=12)
        except sp.TimeoutExpired:
            proc.kill()
            proc.wait(timeout=5)

def private_clients(server, server_log, case):
    spec = importlib.util.spec_from_file_location("offline_launcher", args.client_helper)
    helper = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(helper)
    resources = []
    def stop_all():
        for process in reversed(resources):
            stop_child(process)
    def verify(display, proc, expected, xenv):
        assert display == expected and proc.poll() is None
        path = Path("/proc") / str(proc.pid)
        assert path.joinpath("cwd").readlink() == lab and path.joinpath("comm").read_text().strip() == "Xvfb"
        assert display.encode() in path.joinpath("cmdline").read_bytes().split(b"\0")
        sockets = {os.readlink(fd) for fd in path.joinpath("fd").iterdir() if fd.is_symlink()}
        assert any("socket:[" + row.split()[6] + "]" in sockets
                   for row in path.joinpath("net/unix").read_text().splitlines()
                   if row.endswith("/tmp/.X11-unix/X" + display[1:]))
        assert sp.run(["xdpyinfo", "-display", display], env=xenv, capture_output=True, timeout=4).returncode == 0
    def create(name, display):
        assert not Path("/tmp/.X11-unix/X" + display[1:]).exists()
        assert not Path("/tmp/.X" + display[1:] + "-lock").exists()
        auth = lab / (name + ".auth")
        auth.touch(mode=0o600)
        sp.run(["xauth", "-f", str(auth), "add", display, ".", secrets.token_hex(16)], check=True, env=env)
        xenv = {**env, "DISPLAY": display, "XAUTHORITY": str(auth), "LIBGL_ALWAYS_SOFTWARE": "1",
                "LP_NUM_THREADS": "2", "ALSOFT_DRIVERS": "null"}
        xvfb = sp.Popen(["Xvfb", display, "-screen", "0", "960x640x24", "-nolisten", "tcp", "-auth", str(auth)],
                       cwd=lab, env=env, stdout=sp.DEVNULL, stderr=sp.DEVNULL)
        resources.append(xvfb)
        for _ in range(40):
            if Path("/tmp/.X11-unix/X" + display[1:]).exists(): break
            time.sleep(.1)
        verify(display, xvfb, display, xenv)
        for wrong_display, wrong_proc in ((display + "0", xvfb), (display, server)):
            try:
                verify(wrong_display, wrong_proc, display, xenv)
            except AssertionError:
                continue
            raise AssertionError("Wrong target accepted")
        wrong = lab / (name + "-wrong.auth")
        wrong.touch(mode=0o600)
        assert sp.run(["xdpyinfo", "-display", display], env={**xenv, "XAUTHORITY": str(wrong)},
                      capture_output=True, timeout=4).returncode != 0
        print(name, "private display verified; wrong display, PID and auth denied", flush=True)
        game = lab / (case + "-" + name)
        game.mkdir()
        (game / "mods").mkdir()
        for jar in core:
            shutil.copy2(source / jar, game / "mods" / jar)
        if case == "field":
            for jar in args.field_client_jar:
                shutil.copyfile(jar, game / "mods" / jar.name)
        (game / "options.txt").write_text("lang:pt_br\nrenderDistance:4\nsimulationDistance:5\nmaxFps:15\ntutorialStep:none\n")
        helper.PLAYER = name
        argv = helper.client_command(game)
        argv[argv.index("-Xmx3G")] = {"instances": "-Xmx1400m", "field": "-Xmx4200m"}.get(case, "-Xmx1800m")
        assert argv[-1] == "127.0.0.1:26180" and name in argv
        return argv, game, xenv, xvfb
    def join(name, setup, attempt):
        argv, game, xenv, _ = setup
        log = lab / f"{name}-{attempt}.log"
        with log.open("w") as output:
            client = sp.Popen(argv, cwd=game, env=xenv, stdout=output, stderr=sp.STDOUT)
        resources.append(client)
        # Essentials replaces the vanilla join message. The loopback login is logged in both profiles.
        joined = name + ("[/127.0.0.1:" if case == "field" else " joined the game")
        before = server_log.read_text(errors="replace").count(joined)
        deadline = time.monotonic() + (180 if case == "instances" else 120)
        while time.monotonic() < deadline:
            if server_log.read_text(errors="replace").count(joined) > before:
                return client
            if client.poll() is not None:
                raise RuntimeError(f"Client exited: {log}")
            time.sleep(.4)
        raise TimeoutError(f"Client failed to join: {log}")
    try:
        a = create("SkillLabA", f":{args.display_base}")
        first = join("SkillLabA", a, 1)
        if case == "safari":
            safari_perimeter(server, server_log, first)
            return
        if case == "instances":
            instance_boundary(server, server_log, first)
            return
        if not args.capture_only:
            b = create("SkillLabB", f":{args.display_base + 1}")
            second = join("SkillLabB", b, 1)
            for name in ("SkillLabA", "SkillLabB"):
                command(server, f"execute as {name} run skills pokemon")
            command(server, "kick SkillLabA reconnect-check")
            wait_log(server, server_log, "reconnect-check", 10)
            stop_child(first)
            first = join("SkillLabA", a, 2)
            command(server, "list")
            time.sleep(2)
            print("Two clients joined; A reconnected", flush=True)
        if args.cross:
            cross_capture(server, server_log, [(first, a, "SkillLabA"), (second, b, "SkillLabB")], verify)
            return
        if args.expansion:
            expansion(server, server_log, first, a, verify)
            return
        if args.natural:
            if case == "field":
                time.sleep(5)
                command(server, "tp SkillLabA -8.5 3 -8.5")
                time.sleep(2)
                command(server, "skillsadmin pokemon contexto SkillLabA")
                wait_log(server, server_log, "Contexto Pokémon: BLOQUEADO", 8)
                command(server, "tp SkillLabA 1024.5 3 1024.5")
                time.sleep(5)
                command(server, "skillsadmin pokemon contexto SkillLabA")
                wait_log(server, server_log, "Contexto Pokémon: CAMPO", 8)
                print("Spawn protected, ordinary field available", flush=True)
            natural_fixture(server, server_log, first, a, verify)
            return
        command(server, "fill -6 90 -6 6 90 6 minecraft:stone")
        command(server, "tp SkillLabA 0.5 91 0.5 0 25")
        command(server, "givepokemonother SkillLabA caterpie level=5")
        command(server, "givepokemonother SkillLabA weedle level=5")
        command(server, "execute as SkillLabA run skills pokemon breeder comparar 1 2")
        command(server, "item replace entity SkillLabA hotbar.0 with cobblemon:master_ball 3")
        command(server, "execute positioned 0.5 91 2.5 run spawnpokemon bidoof level=2")
        command(server, "data merge entity @e[type=cobblemon:pokemon,sort=nearest,limit=1,x=0,y=91,z=2,distance=..5] {NoAI:1b}")
        aim = "execute as SkillLabA at @s anchored eyes run tp @s ~ ~ ~ facing entity @e[type=cobblemon:pokemon,sort=nearest,limit=1,distance=..8] eyes"
        command(server, aim)
        time.sleep(3)
        inp_spec = importlib.util.spec_from_file_location("capture_input", Path(__file__).with_name("pokemon-capture-input.py"))
        inp = importlib.util.module_from_spec(inp_spec)
        inp_spec.loader.exec_module(inp)
        _, game, xenv, xvfb = a
        for _ in range(3):
            command(server, aim)
            time.sleep(.4)
            inp.throw_ball(first, xvfb, lab, game, xenv, verify)
            try:
                wait_log(server, server_log, "Pokémon observed first hunter signal", 8)
                break
            except TimeoutError:
                command(server, "data get entity SkillLabA Inventory")
        else:
            raise AssertionError("Manual throw did not produce a capture signal")
        print("Real client completed a capture on a command-spawned fixture; observation only", flush=True)
        command(server, "execute positioned 0.5 91 2.5 run spawnpokemon wooper level=2")
        command(server, "data merge entity @e[type=cobblemon:pokemon,sort=nearest,limit=1,x=0,y=91,z=2,distance=..5] {NoAI:1b}")
        command(server, "item replace entity SkillLabA hotbar.0 with cobblemon:pokedex_red")
        command(server, aim)
        time.sleep(2)
        inp.throw_ball(first, xvfb, lab, game, xenv, verify, hold=5)
        wait_log(server, server_log, "Pokémon observed first researcher signal", 12)
        print("Native scan observed; command-spawned specimen must grant no XP", flush=True)
        import sqlite3
        command(server, "execute as SkillLabA run skills pokemon researcher")
        db = lab / "minimal/world/bigbangskills-pokemon.sqlite"
        until = time.monotonic() + 8
        while not db.is_file() and time.monotonic() < until:
            time.sleep(.2)
        with sqlite3.connect(db.resolve().as_uri() + "?mode=ro", uri=True) as store:
            assert store.execute("SELECT count(*) FROM pokemon_action").fetchone()[0] == 0
        print("Confirmed zero receipts after both administrative fixtures", flush=True)
    finally:
        stop_all()
        if case in {"safari", "instances"}:
            log = lab / "SkillLabA-1.log"
            if log.is_file():
                log.rename(lab / f"{case}-SkillLabA-1.log")

def cross_capture(server, server_log, users, verify):
    import hashlib
    import uuid
    spec = importlib.util.spec_from_file_location("capture_input", Path(__file__).with_name("pokemon-capture-input.py"))
    inp = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(inp)
    db = lab / "minimal/world/bigbangskills-pokemon.sqlite"

    def owner(name):
        return str(uuid.UUID(bytes=hashlib.md5(("OfflinePlayer:" + name).encode()).digest(), version=3))

    def check(name, skill, amount, expected_species):
        for _ in range(100):
            if db.is_file():
                with sqlite3.connect(db.as_uri() + "?mode=ro", uri=True) as conn:
                    entries = conn.execute("SELECT subject,species,xp,variant FROM pokemon_action JOIN pokemon_detail USING(root) WHERE player=? AND skill=?",
                                           (owner(name), skill)).fetchall()
                if entries:
                    assert len(entries) == 1 and entries[0][1:3] == (expected_species, amount), entries
                    if args.properties == "shiny=yes":
                        assert "★" in entries[0][3], entries
                    return entries[0][0]
            time.sleep(.25)
        raise AssertionError(f"Missing {name} {skill} {amount}")

    command(server, "time set 6000")
    for _, _, user in users:
        command(server, f"effect give {user} minecraft:resistance 240 4 true")
        for _ in range(6):
            command(server, f"givepokemonother {user} caterpie level=5")
    subjects = set()
    for index in range(2):
        scanner, catcher = users[index], users[1 - index]
        marker = f"cross_{index}"
        # Reverse roles on a different species, since a prior capture can already complete a dex entry.
        expected_species = cross_species[index]
        nearest = ('@e[type=cobblemon:pokemon,sort=nearest,limit=1,distance=..55,'
                   'nbt={Pokemon:{Species:"' + expected_species + '"}}]')
        target = f"@e[type=cobblemon:pokemon,tag={marker},limit=1]"
        for _ in range(20):
            command(server, f"execute at {scanner[2]} if entity {nearest} run say {marker}_ready")
            time.sleep(1)
            if f"{marker}_ready" in server_log.read_text(errors="replace"):
                break
        else:
            raise AssertionError("Missing second wild Pokémon" if index else "Missing first wild Pokémon")
        command(server, f"execute at {scanner[2]} run tag {nearest} add {marker}")
        command(server, f"data merge entity {target} {{NoAI:1b}}")
        for (proc, setup, name), scan in [(scanner, True), (catcher, False)]:
            _, game, env, xvfb = setup
            item = "pokedex_red" if scan else "master_ball"
            command(server, f"item replace entity {name} hotbar.0 with cobblemon:{item}")
            command(server, f"execute at {target} run tp {name} ~ ~ ~-2.3")
            command(server, f"execute as {name} at @s anchored eyes run tp @s ~ ~ ~ facing entity {target} eyes")
            time.sleep(2)
            inp.throw_ball(proc, xvfb, lab, game, env, verify, hold=5 if scan else .15)
            if scan:
                subject = check(name, "researcher", 18, expected_species)
                command(server, f"execute at {target} run tp {name} ~5 ~ ~5")
            else:
                assert check(name, "hunter", 12, expected_species) == subject and subject not in subjects
                subjects.add(subject)
                inp.controlled_input(proc, xvfb, lab, game, env, verify, screenshot=lab / f"cross-{index}.png")
                print("Distinct scanner and catcher confirmed with full party", expected_species, flush=True)
        time.sleep(1)


def expansion(server, server_log, client, setup, verify):
    root = lab / "minimal"
    rows, fossils = [], []
    (root / "exercise-field").touch()
    wait_log(server, server_log, "FIELD_EVOLVE requested=gyarados", 40)
    client_log = lab / ("SkillLabA-1.log" if args.capture_only else "SkillLabA-2.log")
    command(server, "execute as SkillLabA run skills pokemon bond dupla 1")
    wait_log(client, client_log, "Dupla desta sessão", 8)
    wait_log(server, server_log, "Pokémon observed first evolutionist signal", 30)
    time.sleep(1)
    command(server, "execute as SkillLabA run skills pokemon evolutionist diario")
    wait_log(client, client_log, "cobblemon:magikarp>cobblemon:gyarados", 8)
    command(server, "execute as SkillLabA run mctop evolutionist")
    wait_log(client, client_log, "Evolucionista · Página 1", 8)
    wait_log(client, client_log, "#1 · Nv. 2 · 36 XP", 8)
    command(server, "execute as SkillLabA run skills rank evolutionist")
    wait_log(client, client_log, "Evolucionista · Minha posição", 8)
    command(server, "execute as SkillLabA run skills")
    time.sleep(2)
    spec = importlib.util.spec_from_file_location("capture_input", Path(__file__).with_name("pokemon-capture-input.py"))
    inp = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(inp)
    _, game, xenv, xvfb = setup
    inp.controlled_input(client, xvfb, lab, game, xenv, verify, screenshot=lab / "menu.png")
    for point, name in [((552, 168), "tracks"), ((372, 240), "evolutionist"),
                        ((336, 312), "return"), ((444, 204), "breeder"),
                        ((480, 276), "first"), ((372, 204), "second"), ((408, 204), "comparison")]:
        inp.controlled_input(client, xvfb, lab, game, xenv, verify, button=1, position=point)
        time.sleep(1)
        inp.controlled_input(client, xvfb, lab, game, xenv, verify, screenshot=lab / (name + ".png"))
    wait_log(client, client_log, "Comparação de IVs · 1 / 2", 8)
    command(server, "execute as SkillLabA run skills pokemon bond caderno")
    wait_log(client, client_log, "próximo marco", 8)
    (root / "exercise-pokerod").touch()
    wait_log(server, server_log, "FIELD_FISH spawned=true", 10)
    for _ in range(100):
        try:
            with sqlite3.connect((root / "world/bigbangskills-pokemon.sqlite").as_uri() + "?mode=ro", uri=True) as db:
                rows = db.execute("SELECT skill,species,xp FROM pokemon_action ORDER BY skill").fetchall()
                fossils = db.execute("SELECT species FROM pokemon_fossil").fetchall()
                if len(rows) >= 3: break
        except sqlite3.OperationalError:
            pass
        time.sleep(.4)
    print("Expansion receipts", rows, fossils, flush=True)
    assert [r[::2] for r in rows] == [("bond", 18), ("evolutionist", 36), ("pokeangler", 10)]
    assert fossils == [("cobblemon:omanyte",)]


def natural_fixture(server, server_log, client, setup, verify):
    command(server, "gamerule doImmediateRespawn true")
    command(server, "effect give SkillLabA minecraft:resistance 240 4 true")
    command(server, "time set 6000")
    command(server, "gamerule doDaylightCycle false")
    partner = "machop" if args.battle else "caterpie"
    command(server, f"givepokemonother SkillLabA {partner} level=5")
    command(server, "item replace entity SkillLabA hotbar.0 with cobblemon:pokedex_red")
    spec = importlib.util.spec_from_file_location("capture_input", Path(__file__).with_name("pokemon-capture-input.py"))
    inp = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(inp)
    _, game, xenv, xvfb = setup
    nearby = "@e[type=cobblemon:pokemon,sort=nearest,limit=1,distance=..55]"
    for _ in range(30):
        command(server, f"execute at SkillLabA if entity {nearby} run say LAB_NATURAL_READY")
        time.sleep(2)
        if "LAB_NATURAL_READY" in server_log.read_text():
            break
    else:
        raise AssertionError("The native spawner produced no Pokémon near the client")
    if args.field_client_jar:
        # Essentials also registers /tag. Address the native entity directly in this disposable world.
        command(server, f'execute at SkillLabA run data modify entity {nearby} Tags append value "hml8_target"')
    else:
        command(server, f"execute at SkillLabA run tag {nearby} add hml8_target")
    target = "@e[type=cobblemon:pokemon,tag=hml8_target,limit=1]"
    command(server, f"data get entity {target} Pokemon.Species")
    if args.field_client_jar:
        wait_log(server, server_log, f'has the following entity data: "{species_id}"', 8)
    db = server_log.parent / "world/bigbangskills-pokemon.sqlite"
    def balances():
        if not db.is_file(): return []
        with sqlite3.connect(db.resolve().as_uri() + "?mode=ro", uri=True) as conn:
            if not conn.execute("SELECT 1 FROM sqlite_master WHERE name='pokemon_action'").fetchone(): return []
            return conn.execute("SELECT skill,subject,xp FROM pokemon_action WHERE root NOT LIKE 'fixture/level/%' ORDER BY skill").fetchall()
    def until_receipt(skill, amount):
        deadline = time.monotonic() + 15
        while time.monotonic() < deadline:
            if any(s == skill and xp == amount for s, _, xp in balances()): return
            time.sleep(.3)
        raise AssertionError(f"Expected {skill} receipt with {amount} XP; got {balances()}")
    if args.battle_only:
        wild_battle(server, client, setup, verify, inp, nearby, balances, until_receipt)
        return
    # Stabilize position only. The natural spawner supplied the entity and Pokémon UUID.
    command(server, f"data merge entity {target} {{NoAI:1b}}")
    command(server, f"execute at {target} run tp SkillLabA ~ ~ ~-2.4")
    aim = f"execute as SkillLabA at @s anchored eyes run tp @s ~ ~ ~ facing entity {target} eyes"
    command(server, aim)
    time.sleep(2)
    inp.throw_ball(client, xvfb, lab, game, xenv, verify, hold=5)
    wait_log(server, server_log, "Pokémon observed first researcher signal", 15)
    until_receipt("researcher", 18)
    command(server, "execute as SkillLabA run skills ability mining super_breaker")
    time.sleep(.7)
    inp.controlled_input(client, xvfb, lab, game, xenv, verify, screenshot=lab / "ability-locked.png")
    if args.benefits:
        command(server, "execute as SkillLabA run skills pokemon researcher rota cobblemon:mew")
        client_log = lab / ("SkillLabA-1.log" if args.capture_only else "SkillLabA-2.log")
        wait_log(client, client_log, "Espécie reconhecida · nenhuma rota confirmada nesta montagem.", 8)
        route = "cobblemon:magikarp" if args.water_route else species_id
        command(server, f"execute as SkillLabA run skills pokemon researcher rota {route}")
        wait_log(client, client_log, f"Rota de campo · {route} · catálogo ativo", 10)
        wait_log(client, client_log, "O habitat não garante um encontro.", 8)
        hint = client_log.read_text(errors="replace").split("catálogo ativo de habitats")[-1]
        assert "minecraft:" in hint
        if args.water_route:
            assert any(medium in hint for medium in ("pesca", "submerso", "superfície", "fundo")), hint
        command(server, f"execute as SkillLabA run skills pokemon researcher rota {species_id}")
        wait_log(client, client_log, "Efeito em recarga.", 8)
        print("Runtime catalogue selected a valid biome, skipped missing habitat and persisted route cooldown", flush=True)
    inp.throw_ball(client, xvfb, lab, game, xenv, verify, hold=5)
    time.sleep(1)
    assert len(balances()) == 1
    if args.pulse:
        # Seed the test profile at level 10. The actual impact, rate calculation and capture are native.
        import hashlib
        raw = bytearray(hashlib.md5(b"OfflinePlayer:SkillLabA").digest())
        raw[6] = raw[6] & 15 | 48
        raw[8] = raw[8] & 63 | 128
        owner = str(__import__("uuid").UUID(bytes=bytes(raw)))
        with sqlite3.connect(db) as conn:
            for i in range(35):
                conn.execute("INSERT INTO pokemon_action VALUES(?,?,?,?,?,?,?,?,?,?)",
                             (f"fixture/level/{i}", owner, "hunter", f"fixture-{i}", "cobblemon:pidgey",
                              "minecraft:plains", "2000-01-01", "1999-12-27", 946684800000, 12))
        command(server, "execute as SkillLabA run skills pokemon hunter pulso")
        client_log = lab / ("SkillLabA-1.log" if args.capture_only else "SkillLabA-2.log")
        wait_log(client, client_log, "Pulso ativo por 117 s", 10)
        command(server, "item replace entity SkillLabA hotbar.0 with cobblemon:poke_ball 4")
        for _ in range(3):
            command(server, aim)
            time.sleep(.5)
            inp.throw_ball(client, xvfb, lab, game, xenv, verify)
            try:
                wait_log(client, client_log, "Pulso · taxa da bola", 6)
                break
            except TimeoutError:
                continue
        else:
            raise AssertionError("No boosted rate on a native basic ball impact")
        time.sleep(6)
        print("Native basic ball used a boosted rate on the natural target", flush=True)
        previous = client_log.read_text().count("Efeito em recarga.")
        command(server, "execute as SkillLabA run skills pokemon hunter pulso")
        for _ in range(25):
            if client_log.read_text().count("Efeito em recarga.") > previous: break
            time.sleep(.2)
        else:
            raise AssertionError("Pulse recarga did not prevent a second activation")
    if args.effects_only:
        if args.battle:
            wild_battle(server, client, setup, verify, inp, nearby.replace("sort=nearest", "tag=!hml8_target,sort=nearest"),
                        balances, until_receipt)
        return
    command(server, "item replace entity SkillLabA hotbar.0 with cobblemon:master_ball 3")
    for attempt in range(3):
        if any(skill == "hunter" for skill, _, _ in balances()): break
        command(server, aim)
        time.sleep(.5)
        inp.throw_ball(client, xvfb, lab, game, xenv, verify)
        try:
            until_receipt("hunter", 12)
            break
        except AssertionError:
            if attempt == 2: raise
    rows = balances()
    assert len(rows) == 2 and rows[0][1] == rows[1][1]
    with sqlite3.connect(db.resolve().as_uri() + "?mode=ro", uri=True) as conn:
        species = conn.execute("SELECT DISTINCT species FROM pokemon_action WHERE skill IN ('hunter','researcher')").fetchall()
        assert species == [(species_id,)], species
        print("Confirmed native target", species, flush=True)
    time.sleep(.4)
    inp.controlled_input(client, xvfb, lab, game, xenv, verify, screenshot=lab / "capture-xp.png")
    print("Native spawn, scan and capture share one Pokémon UUID; exact XP 18 and 12", flush=True)
    if args.battle:
        wild_battle(server, client, setup, verify, inp, nearby, balances, until_receipt)


def wild_battle(server, client, setup, verify, inp, nearby, balances, until_receipt):
    _, game, xenv, xvfb = setup
    if args.ball_battle:
        command(server, "item replace entity SkillLabA hotbar.1 with cobblemon:master_ball 3")
    expected = "hunter" if args.ball_battle else "trainer"
    # Use the original partner in slot 1. The second wild enemy must have separate provenance.
    command(server, "item replace entity SkillLabA hotbar.0 with minecraft:air")
    command(server, f"execute at SkillLabA run tag {nearby} add hml8_foe")
    foe = "@e[type=cobblemon:pokemon,tag=hml8_foe,limit=1]"
    command(server, f"data get entity {foe} Pokemon.Species")
    command(server, f"data merge entity {foe} {{NoAI:1b}}")
    command(server, f"execute at {foe} run tp SkillLabA ~ ~ ~-2.1")
    command(server, f"execute as SkillLabA at @s anchored eyes run tp @s ~ ~ ~ facing entity {foe} eyes")
    time.sleep(2)
    inp.controlled_input(client, xvfb, lab, game, xenv, verify, key="r")
    time.sleep(5)
    # Review only frames from the authenticated private display and accept bounded input.
    for step in range(1, 17):
        inp.controlled_input(client, xvfb, lab, game, xenv, verify, screenshot=lab/f"battle-{step}.png")
        print("Battle frame", step, flush=True)
        input_path = lab/f"battle-{step}.input"
        deadline = time.monotonic() + 45
        while not input_path.is_file() and time.monotonic() < deadline:
            if any(skill == expected for skill, _, _ in balances()):
                break
            time.sleep(.3)
        if not input_path.is_file(): break
        action = input_path.read_text().strip()
        if args.ball_battle and action == "throw":
            inp.controlled_input(client, xvfb, lab, game, xenv, verify, key="2", button=3)
        else:
            x, y = map(int, action.split())
            inp.controlled_input(client, xvfb, lab, game, xenv, verify, button=1, position=(x,y))
        time.sleep(6)
        if any(skill == expected for skill, _, _ in balances()): break
        if "Pokémon observed first trainer signal" in (lab / "minimal/server.log").read_text(errors="replace"):
            break
    if args.ball_battle:
        until_receipt("hunter", 12)
        assert len(balances()) == 1
        print("Capture inside a wild battle awarded 12 hunter XP and no trainer XP", flush=True)
        return
    until_receipt("trainer", 10)
    print("Native wild battle victory produced exactly ten skill XP", flush=True)
    if args.benefits:
        # The flat world contains slimes. Keep their knockback out of the stationary-rest check.
        command(server, "difficulty peaceful")
        command(server, "fill 8 80 8 12 80 12 minecraft:stone")
        command(server, "tp SkillLabA 10.5 81 10.5")
        time.sleep(2)
        command(server, "execute as SkillLabA run skills pokemon trainer acampar 6")
        client_log = lab / ("SkillLabA-1.log" if args.capture_only else "SkillLabA-2.log")
        wait_log(client, client_log, "Escolha um participante próprio, vivo e ferido.", 8)
        command(server, "execute as SkillLabA run skills pokemon trainer acampar 1")
        wait_log(client, client_log, "Acampamento iniciado.", 8)
        wait_log(client, client_log, "Acampamento · HP ", 25)
        command(server, "execute as SkillLabA run skills pokemon trainer acampar 1")
        wait_log(client, client_log, "Acampe em até 60 segundos", 8)
        print("Actual injured participant healed after 15-second rest; replay refused", flush=True)

def spawn_pack(root):
    pack = root / "world/datapacks/field-profile"
    species = pack / "data/cobblemon/spawn_pool_world"
    species.mkdir(parents=True)
    (pack / "pack.mcmeta").write_text(json.dumps({"pack":{"pack_format":48,"description":"HML8 spawn weights"}}))
    names = cross_species if args.cross else [args.species]
    rules = [{"id": f"skills-field-test-{i}", "pokemon": (name + " " + args.properties).strip(),
              "type": "pokemon", "spawnablePositionType": "grounded", "bucket": "common", "level": "3",
              "weight": 100000.0, "presets": ["natural"],
              "condition": {"canSeeSky": True, "biomes": ["minecraft:plains"]}}
             for i, name in enumerate(names)]
    (species / "field_test.json").write_text(json.dumps({"enabled": True, "spawns": rules}))

def safari_pack(root):
    def position(x, y, z):
        return {"x": x, "y": y, "z": z}

    regions = [{"id": name, "name": name, "pads": [],
                "species": [{"id": "cobblemon:caterpie", "weight": 1, "level": 5}]}
               for name in ("floresta", "deserto", "oceano", "vale", "ruinas", "draconico")]
    regions[0]["pads"].append({"id": "contexto_lab", "dimension": "minecraft:overworld",
                               "min": position(8, 80, 8), "max": position(14, 96, 14),
                               "entry": position(10, 91, 10), "encounter": position(13, 91, 13)})
    (root / "config/bigbangsafari.json").write_text(json.dumps({
        "seconds": 300, "attempts": 10, "weekendBonus": 3, "weekdayRegions": 6,
        "pokeball": "cobblemon:safari_ball", "dailyFreeTicket": True, "regions": regions
    }))


def safari_perimeter(server, server_log, client):
    client_log = lab / "SkillLabA-1.log"
    command(server, "fill -2 90 -2 2 90 2 minecraft:stone")
    command(server, "fill 8 90 8 14 90 14 minecraft:stone")
    command(server, "tp SkillLabA 0.5 91 0.5")
    command(server, "skillsadmin pokemon contexto SkillLabA")
    wait_log(server, server_log, "bigbangsafari: desconhecido", 10)
    command(server, "execute as SkillLabA run safari ingresso")
    wait_log(client, client_log, "Ingresso diário retirado.", 10)
    command(server, "execute as SkillLabA run safari entrar floresta")
    wait_log(client, client_log, "/safari sair encerra a expedição", 15)
    command(server, "skillsadmin pokemon contexto SkillLabA")
    wait_log(server, server_log, "bigbangsafari: protegido", 15)
    command(server, "execute as SkillLabA run skills pokemon hunter pulso")
    wait_log(client, client_log, "Pulso indisponível neste contexto.", 15)
    command(server, "execute as SkillLabA run safari sair")
    wait_log(client, client_log, "saída voluntária", 15)
    command(server, "skillsadmin pokemon contexto SkillLabA")
    for _ in range(30):
        lines = [line for line in server_log.read_text().splitlines() if "bigbangsafari: " in line]
        if len(lines) >= 3:
            break
        time.sleep(.3)
    assert [line.split("bigbangsafari: ")[1].split()[0] for line in lines] == [
        "desconhecido", "protegido", "desconhecido"
    ], lines
    assert server_log.read_text().count("Contexto Pokémon: BLOQUEADO") == 3
    print("Native Safari admission and exit: desconhecido → protegido → desconhecido; Pulse denied", flush=True)


def instance_boundary(server, server_log, client):
    client_log = lab / "SkillLabA-1.log"

    def state(expected, count):
        command(server, "skillsadmin pokemon contexto SkillLabA")
        for _ in range(40):
            # A covered provider reports the aggregate ClassicGate decision. A veto does not
            # identify which component refused access, so it is intentionally UNKNOWN.
            seen = [line.split("bigbang_instances: ")[1]
                    for line in server_log.read_text().splitlines() if "bigbang_instances: " in line]
            if len(seen) >= count:
                assert seen[count - 1] == expected + " (política clássica verificada)", seen
                return
            time.sleep(.25)
        raise AssertionError(f"Missing Big Bang Instances verdict {expected}")

    command(server, "fill -2 90 -2 2 90 2 minecraft:stone")
    command(server, "forceload add 64 0")
    command(server, "tp SkillLabA 0.5 91 0.5")
    state("livre", 1)
    command(server, "bbiexample open SkillLabA")
    wait_log(server, server_log, "BBI opened ", 10)
    session = next(line.split("BBI opened ")[1].strip()
                   for line in server_log.read_text().splitlines() if "BBI opened " in line)
    command(server, "bbi inspect SkillLabA")
    wait_log(server, server_log, "sessão mundo comum", 10)
    state("desconhecido", 2)
    command(server, "execute as SkillLabA run skills pokemon hunter pulso")
    wait_log(client, client_log, "Pulso indisponível neste contexto.", 10)
    command(server, f"bbiexample join {session} SkillLabA")
    command(server, "bbi inspect SkillLabA")
    wait_log(server, server_log, "sessão " + session, 10)
    state("desconhecido", 3)
    command(server, f"bbiexample leave {session} SkillLabA")
    state("desconhecido", 4)
    command(server, "fill 63 90 0 65 90 2 minecraft:stone")
    command(server, "tp SkillLabA 64.5 91 0.5")
    state("livre", 5)
    command(server, f"bbiexample close {session}")
    assert server_log.read_text().count("Contexto Pokémon: BLOQUEADO") == 5
    print("Instances gate clear outside, veto on perimeter and membership, Pulse refused", flush=True)


def field_spawn(world):
    # One synthetic FTB server team and one claim. EssentialsSpawn rejects an empty region index.
    team = "00000000-0000-4000-8000-000000000001"
    for folder in ("ftbteams/server", "ftbchunks", "serverconfig/bigbangessentials"):
        (world / folder).mkdir(parents=True, exist_ok=True)
    (world / "ftbteams/ftbteams.snbt").write_text(
        '{id:"00000000-0000-4000-8000-000000000002",extra:{},chat_redirected:[]}')
    (world / f"ftbteams/server/{team}.snbt").write_text(
        '{id:"' + team + '",type:"server",ranks:{},properties:{"ftbteams:display_name":"SpawnLab"},'
        'message_history:[],extra:{}}')
    (world / f"ftbchunks/{team}.snbt").write_text(
        '{max_claim_chunks:-1,max_force_load_chunks:-1,last_login_time:0L,'
        'chunks:{"minecraft:overworld":[{x:-1,z:-1,time:1798164883979L}]}}')
    (world / "serverconfig/bigbangessentials/regions.yml").write_text(f"""regions:
  - id: spawn
    enabled: true
    team: {team}
    priority: 100
    dimension: minecraft:overworld
    noFall: true
    noPush: true
    nativeCollision: true
    noHunger: true
""")


def run_case(name, mods, use_clients=False):
    root = lab / name
    root.mkdir()
    runtime = args.runtime.resolve()
    (root / "runtime").symlink_to(runtime, target_is_directory=True)
    (root / "mods").mkdir()
    for jar in mods:
        path = (source / jar).resolve()
        shutil.copy2(path, root / "mods" / path.name)
    shutil.copy2(args.candidate, root / "mods" / "candidate.jar")
    (root / "eula.txt").write_text("eula=true\n")
    (root / "server.properties").write_text("""server-ip=127.0.0.1
server-port=26180
online-mode=false
enable-rcon=false
enable-query=false
view-distance=3
simulation-distance=3
level-type=minecraft:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":62},{"block":"minecraft:dirt","height":3},{"block":"minecraft:grass_block","height":1}]}
spawn-protection=0
""")
    (root / "config/bigbangskills").mkdir(parents=True)
    (root / "config/bigbangskills/pokemon.properties").write_text("mode=active\n"
            + ("clues=true\ncompare-ivs=true\n" if use_clients else "")
            + ("experimental-capture=true\n" if args.natural or args.pulse or name in {"safari", "instances"} else "")
            + ("bond=active\nevolutionist=active\npokeangler=active\nfossils=true\nfishing-encounters=true\n" if args.expansion else "")
            + ("trainer-credit=true\n" if args.battle else "")
            + ("battle-capture=true\n" if args.ball_battle else "")
            + ("field-route=true\nacampamento=true\n" if args.benefits else "")
            + ("pulso=true\n" if args.pulse or name in {"safari", "instances"} else ""))
    if name == "field":
        # LuckPerms normally downloads runtime libraries. Use offline JARs only, never player data or settings.
        libs = source / "luckperms/libs"
        if libs.is_dir():
            (root / "mods/luckperms/libs").mkdir(parents=True)
            for library in libs.glob("*.jar"):
                if library.is_file() and not library.is_symlink():
                    shutil.copyfile(library, root / "mods/luckperms/libs" / library.name)
        field_spawn(root / "world")
        shutil.copyfile(args.field_config, root / "config/bigbangskills/pokemon.properties")
    if name == "safari":
        safari_pack(root)
    if args.battle and args.benefits:
        (root / "disposable-camp-test").touch()
    if args.expansion:
        (root / "disposable-field-test").touch()
    if (args.natural or args.expansion) and name in {"minimal", "field"}:
        spawn_pack(root)
    log = root / "server.log"
    with log.open("w") as output:
        heap = {"instances": "-Xmx1500m", "field": "-Xmx4800m"}.get(name, "-Xmx2800m")
        process = sp.Popen(["java", "-Xms256m", heap, "-XX:ActiveProcessorCount=2",
                            "-Djava.awt.headless=true", "-Duser.home=" + str(root),
                            "-cp", (runtime / "classpath.txt").read_text().strip(),
                            "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"],
                           cwd=root, stdout=output, stderr=sp.STDOUT, stdin=sp.PIPE, text=True, env=env)
    try:
        wait_log(process, log, "Done (")
        command(process, "skillsadmin status")
        # Brigadier resolves the literal only when a compatible adapter was detected.
        command(process, "skills pokemon")
        if len(mods) > 1:
            expected = "true" if name in {"minimal", "field"} else "false"
            wait_log(process, log, "adapter=1.8.4 activeContext=" + expected, 15)
        else:
            assert not (root / "world/bigbangskills-pokemon.sqlite").exists()
            assert "adapter=1.8.4" not in log.read_text(errors="replace")
            command(process, "skillsadmin pokemon contexto SkillLabA")
            wait_log(process, log, "pokemon contexto SkillLabA<--[HERE]", 10)
        if use_clients:
            private_clients(process, log, name)
        time.sleep(2)
        assert process.poll() is None
    finally:
        if process.poll() is None:
            try:
                command(process, "stop")
                process.wait(timeout=30)
            except (OSError, sp.TimeoutExpired):
                stop_child(process)
    assert process.returncode == 0
    assert "All dimensions are saved" in log.read_text(errors="replace")
    print(name, "boot, status and clean save passed", flush=True)
    if name in {"safari", "instances"}:
        db = root / "world/bigbangskills-pokemon.sqlite"
        with sqlite3.connect(db.resolve().as_uri() + "?mode=ro", uri=True) as conn:
            # A protected attempt never needs to initialize the ledger's lazy schema.
            if conn.execute("SELECT 1 FROM sqlite_schema WHERE type='table'").fetchone():
                assert conn.execute("SELECT count(*) FROM pokemon_action").fetchone() == (0,)
                assert conn.execute("SELECT count(*) FROM pokemon_effect").fetchone() == (0,)
        print("No Pokémon XP or effect reservation after the protected attempt", flush=True)
    if args.expansion and name == "minimal":
        db = root / "world/bigbangskills-pokemon.sqlite"
        with sqlite3.connect(db.resolve().as_uri() + "?mode=ro", uri=True) as conn:
            assert conn.execute("SELECT skill,xp FROM pokemon_action ORDER BY skill").fetchall() == [
                ("bond", 18), ("evolutionist", 36), ("pokeangler", 10)]
            assert conn.execute("SELECT species FROM pokemon_fossil").fetchall() == [("cobblemon:omanyte",)]
        print("Three skills and one fossil seal survived a clean server stop", flush=True)
    if args.natural and name in {"minimal", "field"} and use_clients:
        db = root / "world/bigbangskills-pokemon.sqlite"
        with sqlite3.connect(db.resolve().as_uri() + "?mode=ro", uri=True) as conn:
            expected = [] if args.battle_only else [("researcher", 18)]
            if not args.battle_only and not args.effects_only: expected.insert(0, ("hunter", 12))
            if args.cross: expected = [("hunter", 24), ("researcher", 36)]
            if args.ball_battle: expected = [("hunter", 12)]
            elif args.battle: expected.append(("trainer", 10))
            rows = conn.execute("SELECT skill,sum(xp) FROM pokemon_action WHERE root NOT LIKE 'fixture/level/%' GROUP BY skill ORDER BY skill").fetchall()
            if args.effects_only:
                rows = [row for row in rows if row[0] != "hunter"]
            assert rows == expected
            if args.benefits:
                wanted = ([] if args.battle_only else [("route", 1)]) + ([("camp", 1)] if args.battle else [])
                if args.pulse: wanted.append(("pulse", 1))
                assert conn.execute("SELECT effect,count(*) FROM pokemon_effect GROUP BY effect ORDER BY effect").fetchall() == sorted(wanted)
                print("Effect quotas survived server stop and readonly SQLite reopen", flush=True)
        print("Expected field receipts persisted across server stop and SQLite reopen", flush=True)

failed = []
for name, mods, clients in (
    ("without", [api], False),
    ("minimal", core, bool(args.client_helper)),
    ("field", core + complements + [str(p.resolve()) for p in args.protected_jar], bool(args.field_client_jar)),
    ("complements", core + complements + [str(p.resolve()) for p in args.protected_jar], False),
    ("safari", core + [str(args.safari_jar.resolve())] if args.safari_jar else [], True),
    ("instances", core + [str(p.resolve()) for p in args.instances_jars] if args.instances_jars else [], True),
):
    if name == "field" and not (args.case and name in args.case):
        continue
    if name == "safari" and (not args.safari_jar or not args.client_helper):
        continue
    if name == "instances" and (not args.instances_jars or not args.client_helper):
        continue
    if args.case and name not in args.case:
        continue
    try:
        run_case(name, mods, clients)
    except Exception as error:
        print(name, "FAILED", error, flush=True)
        failed.append(name)
if failed:
    raise SystemExit("Failed lab cases: " + ", ".join(failed))

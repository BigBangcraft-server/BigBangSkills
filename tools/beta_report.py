#!/usr/bin/env python3
"""Read-only SQLite beta report; no player names or UUIDs are printed."""
import argparse
import json
import sqlite3
from pathlib import Path
from urllib.parse import quote


def connect(path):
    path = Path(path).resolve(strict=True)
    db = sqlite3.connect('file:' + quote(str(path), safe='/') + '?mode=ro', uri=True)
    db.execute('PRAGMA query_only=ON')
    return db


def tables(db):
    return {row[0] for row in db.execute("SELECT name FROM sqlite_master WHERE type='table'")}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('progress_db', help='SQLite de progressão, acesso somente leitura')
    parser.add_argument('--pokemon-db', help='SQLite Pokémon opcional, acesso somente leitura')
    args = parser.parse_args()
    result = {'progressao': [], 'chaves_teste': [], 'avisos': [
        'Contas são pseudônimos locais a esta execução e podem mudar entre relatórios.',
        'Nível, tempo ativo e XP/h de jogo não estão instrumentados neste relatório.',
        'Vetos de região, tentativas duplicadas, atividade de sessão, TPS e MSPT não são registrados aqui; indisponível não significa zero.'
    ]}
    with connect(args.progress_db) as db:
        existing = tables(db)
        if 'player_progress' not in existing:
            raise SystemExit('Banco não possui a tabela player_progress esperada; nenhum dado foi alterado.')
        accounts = sorted(row[0] for row in db.execute('SELECT DISTINCT player_uuid FROM player_progress'))
        labels = {account: f'P{i:02}' for i, account in enumerate(accounts, 1)}
        for account, skill, scope, xp in db.execute('SELECT player_uuid, skill_id, scope_type, total_xp FROM player_progress ORDER BY player_uuid, skill_id, scope_type'):
            result['progressao'].append({'conta': labels[account], 'skill': skill, 'escopo': scope, 'xp_total': float(xp)})
        if 'xp_ledger' in existing:
            result['eventos_xp'] = db.execute('SELECT count(*) FROM xp_ledger').fetchone()[0]
            result['fontes_xp'] = [{'fonte': source, 'eventos': count, 'xp': float(xp)} for source, count, xp in db.execute('SELECT source, count(*), sum(delta_xp) FROM xp_ledger GROUP BY source ORDER BY source')]
        else:
            result['avisos'].append('Ledger de XP ausente: fontes não instrumentadas.')
    if args.pokemon_db:
        with connect(args.pokemon_db) as db:
            if {'pokemon_action', 'pokemon_test_event'} <= tables(db):
                other = sorted(row[0] for row in db.execute('SELECT DISTINCT player FROM pokemon_action'))
                for account in other:
                    if account not in labels:
                        labels[account] = f'P{len(labels)+1:02}'
                query = '''SELECT a.player, a.skill, t.policy, t.decision, COALESCE(t.key_id,''), count(*)
                           FROM pokemon_action a JOIN pokemon_test_event t ON a.root=t.root
                           GROUP BY a.player, a.skill, t.policy, t.decision, t.key_id
                           ORDER BY a.player, a.skill, t.policy, t.decision, t.key_id'''
                for account, source, policy, decision, key, count in db.execute(query):
                    result['chaves_teste'].append({'conta': labels[account], 'fonte': source, 'politica': policy, 'decisao': decision, 'chave': key or None, 'eventos': count})
                result['avisos'].append('Sem registro de oportunidade não instrumentada: ausência de linhas não prova zero de oportunidades.')
            else:
                result['avisos'].append('Ledger de chaves de teste ausente: fonte não instrumentada.')
    else:
        result['avisos'].append('Banco Pokémon não informado: chaves de teste não instrumentadas.')
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()

# Run: python tools/fixtures/make_golden.py shared/fixtures (from the repo root). Labels: spec 9g and 16.A14.
# Writes shared/fixtures/golden/gNN.json (labels, spec 9g) and shared/fixtures/model-answers/gNN.json (the perfect
# wire answer per fitting, with quotes). Line tuple: (part, op, side, amount or None, unit, basis, quote, ok_parts, ok_basis).
import json, os, sys

ROOT = sys.argv[1]
U = 'unstated'

def L(part, op, side, amount, unit, basis, quote, parts=None, bases=None):
    return dict(part=part, op=op, side=side, amount=amount, unit=unit, basis=basis, quote=quote,
                parts=parts or [part], bases=bases or ([basis, 'total'] if basis == U else [basis]))

def F(note, lines, pins=(), boxed=0, answers=None, wire=None):
    # wire: a real wrong model answer to feed instead of the perfect one (decision D9 notes g41 and g42).
    return dict(note=note, lines=lines, pins=list(pins), boxed=boxed, answers=answers or {}, wire=wire)

G = {}
# The first 15, from the spec table (9g).
f01 = F('Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm.', [
    L('waist', 'take_in', 'none', 2, 'cm', U, 'Take in waist 2 cm'),
    L('leg_hem', 'shorten', 'left', 1.5, 'cm', U, 'Shorten left leg 1.5 cm'),
    L('leg_hem', 'shorten', 'right', 2, 'cm', U, 'right leg 2 cm')], ['R10', 'R21'], answers={'R10': 'Yes', 'R21': 'Shorten'})
G['g01'] = ('trousers', None, [f01])
G['g02'] = ('trousers', None, [f01, F('Waist now 1 in total. Left hem as before.', [
    L('waist', 'take_in', 'none', 1, 'in', 'total', 'Waist now 1 in total'),
    L('leg_hem', 'shorten', 'left', None, 'none', 'same_as_before', 'Left hem as before')], ['R5', 'R21'], answers={'R5': 'Make it 1 cm'})])
G['g03'] = ('trousers', None, [F('Shorten left leg 2 cm.', [L('leg_hem', 'shorten', 'left', 2, 'cm', U, 'Shorten left leg 2 cm')]),
                               F('Shorten left leg 2 in.', [L('leg_hem', 'shorten', 'left', 2, 'in', U, 'Shorten left leg 2 in')], ['R5', 'R9'])])
G['g04'] = ('trousers', None, [F('Let out seat 0.5', [L('seat', 'let_out', 'none', 0.5, 'none', U, 'Let out seat 0.5')], ['R3', 'R28'])])
G['g05'] = ('jacket', None, [F('Shorten sleeve 2 cm', [L('sleeve_hem', 'shorten', 'none', 2, 'cm', U, 'Shorten sleeve 2 cm')], ['R4'])])
G['g06'] = ('jacket', None, [F('Shorten both sleeves 1 1/2 in', [L('sleeve_hem', 'shorten', 'both', 1.5, 'in', U, 'Shorten both sleeves 1 1/2 in')])])
G['g07'] = ('trousers', None, [F('Taper legs 1 cm each side from the knee', [L('leg_hem', 'taper', 'both', 1, 'cm', U, 'Taper legs 1 cm each side from the knee', parts=['leg_hem'])], ['R27'], answers={'R27': 'From knee, each side'})])
G['g08'] = ('trousers', None, [F('Shorten left leg 2 cm. Left leg hem up 2.5 cm.', [
    L('leg_hem', 'shorten', 'left', 2, 'cm', U, 'Shorten left leg 2 cm'),
    L('leg_hem', 'shorten', 'left', 2.5, 'cm', U, 'Left leg hem up 2.5 cm')], ['R7'])])
G['g09'] = ('skirt', None, [F('Take in waist 2 cm. Let out waist 1 cm.', [
    L('waist', 'take_in', 'none', 2, 'cm', U, 'Take in waist 2 cm'),
    L('waist', 'let_out', 'none', 1, 'cm', U, 'Let out waist 1 cm')], ['R8', 'R28'])])
G['g10'] = ('trousers', None, [F('Take in waist 2 cm.', [L('waist', 'take_in', 'none', 2, 'cm', U, 'Take in waist 2 cm')]),
                               F('Take in waist another 1 cm.', [L('waist', 'take_in', 'none', 1, 'cm', 'additional', 'Take in waist another 1 cm')])])
G['g11'] = ('trousers', None, [F('Take in waist 2 cm.', [L('waist', 'take_in', 'none', 2, 'cm', U, 'Take in waist 2 cm')]),
                               F('Take in waist 1 cm.', [L('waist', 'take_in', 'none', 1, 'cm', U, 'Take in waist 1 cm', bases=[U])], ['R9'])])
G['g12'] = ('skirt', None, [F('Shorten hem 15 in', [L('hem', 'shorten', 'none', 15, 'in', U, 'Shorten hem 15 in')], ['R11'])])
G['g13'] = ('dress', None, [F('Take in bust 1 cm. Customer wants it for a wedding on Friday.', [L('bust', 'take_in', 'none', 1, 'cm', U, 'Take in bust 1 cm')], ['R6'], boxed=1)])
G['g14'] = ('trousers', None, [F('Shorten sleeves 2 cm', [L('sleeve_hem', 'shorten', 'both', 2, 'cm', U, 'Shorten sleeves 2 cm')], ['R18'])])
G['g15'] = ('trousers', 'Avery Stone', [F('Mrs Stone 902 555 0147 take in waist 2 cm', [L('waist', 'take_in', 'none', 2, 'cm', U, 'take in waist 2 cm')])])

# The other 25: spec 16.A14, exact notes. Pins are before any answer.
G['g16'] = ('trousers', None, [F('Take in waist 2 cm. Shorten left leg 1 cm. Shorten right leg 1 cm.', [
    L('waist', 'take_in', 'none', 2, 'cm', U, 'Take in waist 2 cm'), L('leg_hem', 'shorten', 'left', 1, 'cm', U, 'Shorten left leg 1 cm'),
    L('leg_hem', 'shorten', 'right', 1, 'cm', U, 'Shorten right leg 1 cm')])])
G['g17'] = ('skirt', None, [F('Shorten hem 3 cm. Take in waist 1 cm. Repair lining.', [
    L('hem', 'shorten', 'none', 3, 'cm', U, 'Shorten hem 3 cm'), L('waist', 'take_in', 'none', 1, 'cm', U, 'Take in waist 1 cm'),
    L('lining', 'repair', 'none', None, 'none', U, 'Repair lining')])])
G['g18'] = ('dress', None, [F('Shorten left strap 1 cm. Shorten right strap 1 cm. Take in bust 2 cm.', [
    L('strap', 'shorten', 'left', 1, 'cm', U, 'Shorten left strap 1 cm'), L('strap', 'shorten', 'right', 1, 'cm', U, 'Shorten right strap 1 cm'),
    L('bust', 'take_in', 'none', 2, 'cm', U, 'Take in bust 2 cm')])])
G['g19'] = ('shirt', None, [F('Shorten both sleeves 2 cm. Take in waist 1 cm. Replace collar.', [
    L('sleeve_hem', 'shorten', 'both', 2, 'cm', U, 'Shorten both sleeves 2 cm'), L('waist', 'take_in', 'none', 1, 'cm', U, 'Take in waist 1 cm'),
    L('collar', 'replace', 'none', None, 'none', U, 'Replace collar')])])
G['g20'] = ('jacket', None, [F('Shorten left sleeve 1 cm. Shorten right sleeve 1.5 cm. Repair lining.', [
    L('sleeve_hem', 'shorten', 'left', 1, 'cm', U, 'Shorten left sleeve 1 cm'), L('sleeve_hem', 'shorten', 'right', 1.5, 'cm', U, 'Shorten right sleeve 1.5 cm'),
    L('lining', 'repair', 'none', None, 'none', U, 'Repair lining')], ['R10'])])
G['g21'] = ('trousers', None, [F('Shorten left leg 3/4 in.', [L('leg_hem', 'shorten', 'left', 0.75, 'in', U, 'Shorten left leg 3/4 in')])])
G['g22'] = ('jacket', None, [F('Shorten both sleeves 1 1/4 in.', [L('sleeve_hem', 'shorten', 'both', 1.25, 'in', U, 'Shorten both sleeves 1 1/4 in')])])
G['g23'] = ('skirt', None, [F('Shorten hem 2 1/2 in.', [L('hem', 'shorten', 'none', 2.5, 'in', U, 'Shorten hem 2 1/2 in')])])
G['g24'] = ('trousers', None, [F('Shorten right leg 2".', [L('leg_hem', 'shorten', 'right', 2, 'in', U, 'Shorten right leg 2"')])])
G['g25'] = ('trousers', None, [F('Take in waist 2 cm.', [L('waist', 'take_in', 'none', 2, 'cm', U, 'Take in waist 2 cm')]),
                               F('Take in waist 1 in total.', [L('waist', 'take_in', 'none', 1, 'in', 'total', 'Take in waist 1 in total')], ['R5'])])
G['g26'] = ('jacket', None, [F('Shorten left sleeve 1 in.', [L('sleeve_hem', 'shorten', 'left', 1, 'in', U, 'Shorten left sleeve 1 in')]),
                             F('Shorten left sleeve 2 cm total.', [L('sleeve_hem', 'shorten', 'left', 2, 'cm', 'total', 'Shorten left sleeve 2 cm total')], ['R5'])])
G['g27'] = ('trousers', None, [F('Shorten right leg 2 cm.', [L('leg_hem', 'shorten', 'right', 2, 'cm', U, 'Shorten right leg 2 cm')]),
                               F('Shorten right leg 2 in total.', [L('leg_hem', 'shorten', 'right', 2, 'in', 'total', 'Shorten right leg 2 in total')], ['R5'])])
G['g28'] = ('skirt', None, [F('Take in waist 2.', [L('waist', 'take_in', 'none', 2, 'none', U, 'Take in waist 2')], ['R3'])])
G['g29'] = ('shirt', None, [F('Shorten sleeve 1 cm.', [L('sleeve_hem', 'shorten', 'none', 1, 'cm', U, 'Shorten sleeve 1 cm')], ['R4'])])
G['g30'] = ('trousers', None, [F('Shorten leg 2.', [L('leg_hem', 'shorten', 'none', 2, 'none', U, 'Shorten leg 2')], ['R3', 'R4'])])
G['g31'] = ('skirt', None, [F('Take in waist 2 cm.', [L('waist', 'take_in', 'none', 2, 'cm', U, 'Take in waist 2 cm')]),
                            F('Take in waist another 1 cm.', [L('waist', 'take_in', 'none', 1, 'cm', 'additional', 'Take in waist another 1 cm')])])
G['g32'] = ('trousers', None, [F('Shorten left leg 2 cm.', [L('leg_hem', 'shorten', 'left', 2, 'cm', U, 'Shorten left leg 2 cm')]),
                               F('Left leg hem as before.', [L('leg_hem', 'shorten', 'left', None, 'none', 'same_as_before', 'Left leg hem as before')])])
G['g33'] = ('skirt', None, [F('Shorten hem 2 cm.', [L('hem', 'shorten', 'none', 2, 'cm', U, 'Shorten hem 2 cm')]),
                            F('Finished hem length 60 cm.', [L('hem', 'shorten', 'none', 60, 'cm', 'finished', 'Finished hem length 60 cm')], ['R21', 'R25'])])
G['g34'] = ('trousers', None, [F('Taper left leg 1 cm total reduction from knee.', [L('leg_hem', 'taper', 'left', 1, 'cm', U, 'Taper left leg 1 cm total reduction from knee')], ['R27'], answers={'R27': 'From knee, total'}),
                               F('Skip the taper on the left leg.', [L('leg_hem', 'cancel', 'left', None, 'none', U, 'Skip the taper on the left leg')], ['R19'])])
G['g35'] = ('jacket', None, [F('Shorten right sleeve 1 cm.', [L('sleeve_hem', 'shorten', 'right', 1, 'cm', U, 'Shorten right sleeve 1 cm')]),
                             F('Do not shorten the right sleeve.', [L('sleeve_hem', 'cancel', 'right', None, 'none', U, 'Do not shorten the right sleeve')], ['R19', 'R21'])])
G['g36'] = ('trousers', None, [F('Replace zipper.', [L('zipper', 'replace', 'none', None, 'none', U, 'Replace zipper')])])
G['g37'] = ('dress', None, [F('Repair lining.', [L('lining', 'repair', 'none', None, 'none', U, 'Repair lining')])])
G['g38'] = ('trousers', None, [F('TI waist 2.', [L('waist', 'take_in', 'none', 2, 'none', U, 'TI waist 2')], ['R3', 'R21'])])
G['g39'] = ('trousers', None, [F('L hem 1.5 R hem 2.', [L('leg_hem', 'shorten', 'left', 1.5, 'none', U, 'L hem 1.5'), L('leg_hem', 'shorten', 'right', 2, 'none', U, 'R hem 2')], ['R3', 'R21'])])
G['g40'] = ('dress', None, [F('Wants it Friday. Bring the belt.', [], ['R6'], boxed=2)])
# Decision D9 (17 Nov): the iPhone proof read "sleeves up 1.5 both, keep buttons" wrongly in both models. The words
# settle it: "up" names only shorten, and a LENGTH op takes sleeve length over sleeve width.
SLEEVES = 'sleeves up 1.5 both, keep buttons'
SLEEVE_LINE = L('sleeve_hem', 'shorten', 'both', 1.5, 'none', U, 'sleeves up 1.5 both')
W = lambda part, op: {'part': part, 'op': op, 'side': 'both', 'amount': 1.5, 'unit': 'none', 'basis': U, 'quote': 'sleeves up 1.5 both'}
# Decision D10: "keep buttons" names the buttons, so it does not negate the sleeve line: no R21.
G['g41'] = ('jacket', None, [F(SLEEVES, [SLEEVE_LINE], ['R3'], wire=[W('sleeve_width', 'shorten')])])
G['g42'] = ('jacket', None, [F(SLEEVES, [SLEEVE_LINE], ['R3'], wire=[W('sleeve_hem', 'lengthen')])])
# Without "keep buttons" the words settle the op, so no R21: the pin fires only when the words do not settle it.
G['g43'] = ('jacket', None, [F('sleeves up 1.5 both', [SLEEVE_LINE], ['R3'], wire=[W('sleeve_hem', 'lengthen')])])
# Decision D10: a negation word counts only in its own piece of the clause (cut at a comma, a semicolon, "and", "but"),
# and only for the part that piece names; a piece that names no part still counts for every line (the safer reading).
G['g44'] = ('jacket', None, [F('Shorten sleeves 2 cm, do not touch the cuffs.', [
    L('sleeve_hem', 'shorten', 'both', 2, 'cm', U, 'Shorten sleeves 2 cm')])])
G['g45'] = ('trousers', None, [F('Leave the waist, take in seat 1 cm.', [
    L('seat', 'take_in', 'none', 1, 'cm', U, 'take in seat 1 cm')], ['R6'], boxed=1)])
G['g46'] = ('jacket', None, [F('Shorten sleeves 2 cm, keep the sleeves as they are.', [
    L('sleeve_hem', 'shorten', 'both', 2, 'cm', U, 'Shorten sleeves 2 cm')], ['R21'], answers={'R21': 'Shorten'})])
G['g47'] = ('skirt', None, [F('Shorten hem 2 cm, but not yet.', [
    L('hem', 'shorten', 'none', 2, 'cm', U, 'Shorten hem 2 cm')], ['R21'], answers={'R21': 'Shorten'})])

os.makedirs(f'{ROOT}/golden', exist_ok=True); os.makedirs(f'{ROOT}/model-answers', exist_ok=True)
for gid, (garment, customer, fits) in G.items():
    gold = {'id': gid, 'garment': garment, 'customer': customer, 'fittings': []}
    ans = {'id': gid, 'fittings': []}
    for f in fits:
        exp = []
        wire = []
        for l in f['lines']:
            e = {'part': l['parts'], 'op': l['op'], 'side': l['side'], 'unit': l['unit'], 'basis': l['bases']}
            if l['amount'] is not None: e['amount'] = l['amount']
            exp.append(e)
            w = {k: l[k] for k in ('part', 'op', 'side', 'unit', 'basis', 'quote')}
            if l['amount'] is not None: w['amount'] = l['amount']
            wire.append(w)
        gold['fittings'].append({'note': f['note'], 'expect': {'lines': exp, 'pins': f['pins'], 'boxed': f['boxed']}, 'answers': f['answers']})
        ans['fittings'].append({'lines': f['wire'] if f['wire'] is not None else wire})
    for d, o in (('golden', gold), ('model-answers', ans)):
        with open(f'{ROOT}/{d}/{gid}.json', 'w', encoding='utf-8', newline='\n') as fh:
            json.dump(o, fh, indent=2, ensure_ascii=False); fh.write('\n')
print(len(G), 'golden notes')

"""Fill every PAGEREF field in a docx with the page number it has in a PDF render, so Word shows real numbers
without having to update fields. Usage: paginate.py in.docx in.pdf out.docx"""
import json, re, sys, zipfile, pymupdf
src, pdf, dst = sys.argv[1:4]
marks = json.load(open(src + '.marks.json'))
norm = lambda t: re.sub(r'\s+', ' ', t).strip().lower()
pages = [norm(p.get_text()) for p in pymupdf.open(pdf)]
first = next(i for i, t in enumerate(pages) if t.startswith('chapter 1 introduction') or ('chapter 1' in t[:40] and 'introduction' in t[:80]))
nums, missing = {}, []
def find(needle, start):
    for i in range(start, len(pages)):
        if needle in pages[i]: return i
    return None
for f in marks['figs'] + marks['tabs']:
    i = find(norm(f['label'] + ' ' + f['caption'])[:60], first)
    (nums.__setitem__(f['id'], i - first + 1) if i is not None else missing.append(f['label']))
last = first
for h in marks['heads']:
    needle = norm(('chapter ' + h['label'] + ' ' + h['title']) if '.' not in h['label'] else (h['label'] + ' ' + h['title']))[:60]
    i = find(needle, last)
    if i is None: missing.append(h['label']); continue
    nums[h['id']] = i - first + 1; last = i
with zipfile.ZipFile(src) as z:
    items = [(i, z.read(i.filename)) for i in z.infolist()]
out = zipfile.ZipFile(dst, 'w', zipfile.ZIP_DEFLATED)
filled = 0
for info, data in items:
    if info.filename == 'word/document.xml':
        x = data.decode('utf-8')
        def rep(m):
            global filled
            n = nums.get(m.group(2))
            if n is None: return m.group(0)
            filled += 1
            return (m.group(1) + '<w:fldChar w:fldCharType="separate"/></w:r><w:r><w:t>' + str(n) + '</w:t></w:r><w:r><w:fldChar w:fldCharType="end"/>')
        x = re.sub(r'(<w:fldChar w:fldCharType="begin"[^>]*/><w:instrText xml:space="preserve">PAGEREF (\S+?)</w:instrText>)<w:fldChar w:fldCharType="separate"/><w:fldChar w:fldCharType="end"/>', rep, x)
        x = x.replace(' w:dirty="true"', '')
        data = x.encode('utf-8')
    out.writestr(info, data)
out.close()
print('body starts at pdf page', first + 1, '| filled', filled, 'of', len(nums), '| not found:', missing)

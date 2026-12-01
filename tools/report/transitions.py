# Adds a smooth Morph transition (Fade fallback for older PowerPoint) to every slide of a .pptx, in place.
import re, sys, zipfile, shutil, os
src = sys.argv[1]; tmp = src + '.tmp'
T = ('<mc:AlternateContent xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006">'
     '<mc:Choice xmlns:p159="http://schemas.microsoft.com/office/powerpoint/2015/09/main" Requires="p159">'
     '<p:transition xmlns:p14="http://schemas.microsoft.com/office/powerpoint/2010/main" spd="slow" p14:dur="900"><p159:morph option="byObject"/></p:transition>'
     '</mc:Choice><mc:Fallback><p:transition spd="med"><p:fade/></p:transition></mc:Fallback></mc:AlternateContent>')
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED) as zout:
    n = 0
    for item in zin.infolist():
        data = zin.read(item.filename)
        if re.fullmatch(r'ppt/slides/slide\d+\.xml', item.filename):
            s = data.decode('utf-8')
            s = re.sub(r'<p:transition[^>]*/>|<p:transition[\s\S]*?</p:transition>', '', s)
            if '<p:timing' in s: s = s.replace('<p:timing', T + '<p:timing', 1)
            else: s = s.replace('</p:sld>', T + '</p:sld>')
            data = s.encode('utf-8'); n += 1
        zout.writestr(item, data)
shutil.move(tmp, src); print('transitions added to', n, 'slides')

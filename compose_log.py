p='app/src/main/java/com/shyan/dreamin/ui/screens/LyricsScreen.kt';s=open(p).read()
a='        when (page) {\n' if False else '            when (page) {'
assert s.count(a)==1
s=s.replace(a,'            androidx.compose.runtime.SideEffect { android.util.Log.i("GLASS", "DRAW page ${page::class.simpleName} ${(page as? LyricsPage.Timed)?.lines?.size}") }\n'+a)
b='        ) { index ->\n'
assert s.count(b)==1
s=s.replace(b,b+'            android.util.Log.i("GLASS", "DRAW line $index of ${lines.size}")\n')
open(p,'w').write(s)

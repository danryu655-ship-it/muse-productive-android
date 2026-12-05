package com.danryu.museproductive

/**
 * Potongan JavaScript buat mesin relay — ditulis dari nol buat aplikasi ini.
 *
 * Prinsip: aplikasi TIDAK menebak elemen halaman Muse. Sekali per akun,
 * pemilik mengetuk sendiri (1) kolom ketik, (2) tombol kirim, (3) satu
 * balon balasan Muse — yang disimpan hanya SELECTOR CSS-nya + sidik jari
 * (hash cuplikan teks), bukan isi percakapan. Kirim + panen sesudahnya
 * memakai selector hasil kalibrasi itu.
 *
 * Semua fungsi mengembalikan string JSON (JSON.stringify) supaya sisi
 * Kotlin tinggal mengupasnya.
 */
object RelayJs {

    /** Bangun selector CSS unik buat satu elemen (id unik, atau rantai tag+kelas). */
    private const val SELECTOR_BUILDER = """
        (function(el){
          if(!el || el===document.body) return 'body';
          var parts=[];
          var cur=el;
          while(cur && cur!==document.body && parts.length<8){
            var s=cur.tagName.toLowerCase();
            if(cur.id){ s+='#'+cur.id; parts.unshift(s); break; }
            if(cur.className && typeof cur.className==='string'){
              var cls=cur.className.trim().split(/\s+/).filter(function(c){return c && c.indexOf(':')<0;}).slice(0,2).join('.');
              if(cls) s+='.'+cls;
            }
            var sib=cur.parentNode?cur.parentNode.children:null;
            if(sib && sib.length>1){
              var idx=1, same=0;
              for(var i=0;i<sib.length;i++){
                if(sib[i].tagName===cur.tagName){ same++; if(sib[i]===cur) idx=same; }
              }
              if(same>1) s+=':nth-of-type('+idx+')';
            }
            parts.unshift(s);
            cur=cur.parentNode;
          }
          return parts.join(' > ');
        })
    """

    /** Pasang penangkap ketuk buat satu langkah kalibrasi (1=input, 2=kirim, 3=balon). */
    fun captureJs(step: Int): String = """
        (function(){
          if(window.__mpCap){ document.removeEventListener('click', window.__mpCap, true); }
          window.__mpCap=function(ev){
            ev.preventDefault(); ev.stopPropagation();
            var sel=($SELECTOR_BUILDER)(ev.target);
            var txt=(ev.target.innerText||'').slice(0,200);
            document.removeEventListener('click', window.__mpCap, true);
            window.__mpCap=null;
            window.MpBridge.onCapture($step, sel, txt);
            return false;
          };
          document.addEventListener('click', window.__mpCap, true);
          return JSON.stringify({ok:true});
        })();
    """.trimIndent()

    /** 1 bila kolom ketik kalibrasi ada di DOM (tanda sudah login + di halaman chat). */
    fun checkLoginJs(inputSelector: String): String =
        "JSON.stringify({login: !!document.querySelector(${q(inputSelector)})});"

    /** Sidik jari chat terkunci: selector ketemu + hash cuplikan teks balon. */
    fun fingerprintJs(inputSelector: String, replySelector: String): String = """
        (function(){
          var inp=!!document.querySelector(${q(inputSelector)});
          var reps=[].slice.call(document.querySelectorAll(${q(replySelector)})).slice(-5)
            .map(function(e){return (e.innerText||'').trim();});
          var h=0, s=reps.join('|');
          for(var i=0;i<s.length;i++){ h=((h<<5)-h+s.charCodeAt(i))|0; }
          return JSON.stringify({input:inp, replyCount:reps.length, hash:String(h)});
        })();
    """.trimIndent()

    /** Isi kolom ketik + klik kirim, lalu pastikan teks terkirim muncul di DOM. */
    fun sendJs(inputSelector: String, sendSelector: String, text: String): String = """
        (function(){
          var inp=document.querySelector(${q(inputSelector)});
          if(!inp) return JSON.stringify({ok:false, error:'kolom ketik tidak ketemu'});
          var setter=Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype,'value')
            || Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value');
          if(setter && setter.set){ setter.set.call(inp, ${q(text)}); }
          else { inp.value=${q(text)}; }
          inp.dispatchEvent(new Event('input',{bubbles:true}));
          inp.dispatchEvent(new Event('change',{bubbles:true}));
          var btn=document.querySelector(${q(sendSelector)});
          if(!btn) return JSON.stringify({ok:false, error:'tombol kirim tidak ketemu'});
          btn.click();
          return JSON.stringify({ok:true});
        })();
    """.trimIndent()

    /** Cuplikan semua teks balon balasan yang terlihat sekarang. */
    fun snapshotJs(replySelector: String): String = """
        (function(){
          var out=[];
          var els=document.querySelectorAll(${q(replySelector)});
          for(var i=0;i<els.length;i++){
            var t=(els[i].innerText||'').trim();
            if(t) out.push(t);
          }
          return JSON.stringify({texts:out});
        })();
    """.trimIndent()

    /** Apakah teks terkirim sudah tampil di DOM (verifikasi kirim). */
    fun sentVisibleJs(text: String): String = """
        (function(){
          var needle=${q(text)};
          var found=document.body && document.body.innerText
            ? document.body.innerText.indexOf(needle)>=0 : false;
          return JSON.stringify({found:found});
        })();
    """.trimIndent()

    /** Escape satu string Kotlin jadi literal string JS yang aman. */
    fun q(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(c)
            }
        }
        sb.append("\"")
        return sb.toString()
    }

    /** Kupas hasil evaluateJavascript (string JSON berlapis kutip). */
    fun unquoteJsResult(raw: String?): String? {
        if (raw == null || raw == "null") return null
        var s = raw.trim()
        if (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length - 1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
        }
        return s
    }
}

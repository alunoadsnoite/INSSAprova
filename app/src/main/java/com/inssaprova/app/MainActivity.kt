package com.inssaprova.app
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.inssaprova.app.ui.StudyViewModel
import org.json.JSONArray

private val teal = Color(0xFF006D77)
class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { StudyApp() } }
}
@Composable fun StudyApp(vm: StudyViewModel = viewModel()) {
 val questions by vm.questions.collectAsState()
 val attempts by vm.attempts.collectAsState()
 var tab by remember { mutableIntStateOf(0) }
 var subject by remember { mutableStateOf<String?>(null) }
 var current by remember { mutableIntStateOf(0) }
 var selected by remember { mutableStateOf<Int?>(null) }
 val filtered = remember(questions, subject) { questions.filter { subject == null || it.subject == subject } }
 MaterialTheme(colorScheme = lightColorScheme(primary = teal)) {
 Scaffold(topBar = { Surface(color = teal) { Text("INSS Aprova · Estudos independentes", color = Color.White, modifier = Modifier.fillMaxWidth().padding(18.dp)) } },
 bottomBar = { NavigationBar { listOf("Início", "Questões", "Resultados").forEachIndexed { i, name -> NavigationBarItem(selected = tab == i, onClick = { tab = i; selected = null }, icon = { Text(listOf("⌂", "?", "%")[i]) }, label = { Text(name) }) } } }) { pad ->
 Column(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
 when(tab) {
  0 -> { Text("Preparação para Técnico do Seguro Social", style = MaterialTheme.typography.headlineSmall)
   Spacer(Modifier.height(12.dp)); Text("Aplicativo independente. Sem vínculo com o INSS ou com o Governo Federal.")
   Spacer(Modifier.height(20.dp)); Text("Disciplinas disponíveis", style = MaterialTheme.typography.titleMedium)
   questions.map { it.subject }.distinct().forEach { s -> TextButton(onClick = { subject = s; current = 0; selected = null; tab = 1 }) { Text(s) } }
   Button(onClick = { subject = null; current = 0; selected = null; tab = 1 }) { Text("Praticar todas as questões") }
  }
  1 -> {
   if (filtered.isEmpty()) Text("Nenhuma questão disponível.") else {
    val q = filtered[current.coerceIn(filtered.indices)]
    Text("Questão ${current + 1} de ${filtered.size} · ${q.subject}", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(14.dp)); Text(q.prompt)
    Spacer(Modifier.height(12.dp))
    val options = remember(q.id) { JSONArray(q.optionsJson).let { arr -> (0 until arr.length()).map { arr.getString(it) } } }
    options.forEachIndexed { index, option -> OutlinedButton(onClick = { if (selected == null) { selected = index; vm.answer(q,index) } }, enabled = selected == null, modifier = Modifier.fillMaxWidth()) { Text("${'A' + index}. $option") } }
    if (selected != null) {
     Text(if (selected == q.correctIndex) "Resposta correta" else "Resposta incorreta. Gabarito: ${'A' + q.correctIndex}", color = if (selected == q.correctIndex) teal else MaterialTheme.colorScheme.error)
     Text(q.explanation)
     Spacer(Modifier.height(10.dp))
     Button(onClick = { current = (current + 1) % filtered.size; selected = null }) { Text("Próxima questão") }
    }
    TextButton(onClick = { subject = null; current = 0; selected = null }) { Text("Ver todas as disciplinas") }
   }
  }
  else -> {
   Text("Seu desempenho", style = MaterialTheme.typography.headlineSmall)
   Text("Respostas registradas: ${attempts.size}")
   Text("Acertos: ${attempts.count { it.correct }}")
   Text("Taxa de acerto: ${if (attempts.isEmpty()) 0 else attempts.count { it.correct } * 100 / attempts.size}%")
   Spacer(Modifier.height(12.dp))
   Text("Histórico armazenado somente neste dispositivo.")
  }
 }
 }
 }
 }
}
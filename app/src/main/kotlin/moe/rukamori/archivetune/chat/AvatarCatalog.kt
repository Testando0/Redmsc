package moe.rukamori.archivetune.chat

import androidx.annotation.DrawableRes
import moe.rukamori.archivetune.R

data class ChatAvatar(
    val id: String,
    val label: String,
    @DrawableRes val resource: Int,
)

object AvatarCatalog {
    val options = listOf(
        ChatAvatar("astronaut", "Astronauta", R.drawable.avatar_astronaut),
        ChatAvatar("fada_roxa", "Fada roxa", R.drawable.avatar_fada_roxa),
        ChatAvatar("fantasminha_bruxinha", "Fantasminha bruxinha", R.drawable.avatar_fantasminha_bruxinha),
        ChatAvatar("fox", "Raposa", R.drawable.avatar_fox),
        ChatAvatar("frog", "Sapo", R.drawable.avatar_frog),
        ChatAvatar("lion", "Leão", R.drawable.avatar_lion),
        ChatAvatar("octopus", "Polvo", R.drawable.avatar_octopus),
        ChatAvatar("owl", "Coruja", R.drawable.avatar_owl),
        ChatAvatar("star_cloud", "Nuvem estrelada", R.drawable.avatar_star_cloud),
        ChatAvatar("tiger", "Tigre", R.drawable.avatar_tiger),
        ChatAvatar("unicorn", "Unicórnio", R.drawable.avatar_unicorn),
        ChatAvatar("whale", "Baleia", R.drawable.avatar_whale),
    )

    val default: ChatAvatar = options.first { it.id == "fox" }
    fun find(id: String?): ChatAvatar = options.firstOrNull { it.id == id } ?: default
}

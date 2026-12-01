package moe.rukamori.archivetune.chat

import androidx.annotation.DrawableRes
import moe.rukamori.archivetune.R

data class ChatAvatarOption(
    val key: String,
    val label: String,
    @DrawableRes val resourceId: Int,
)

val ChatAvatarOptions = listOf(
    ChatAvatarOption("astronaut.png", "Astronauta", R.drawable.chat_avatar_astronaut),
    ChatAvatarOption("fada-roxa.png", "Fada roxa", R.drawable.chat_avatar_fada_roxa),
    ChatAvatarOption("fantasminha-bruxinha.png", "Fantasminha bruxinha", R.drawable.chat_avatar_fantasminha_bruxinha),
    ChatAvatarOption("fox.png", "Raposa", R.drawable.chat_avatar_fox),
    ChatAvatarOption("frog.png", "Sapo", R.drawable.chat_avatar_frog),
    ChatAvatarOption("lion.png", "Leão", R.drawable.chat_avatar_lion),
    ChatAvatarOption("octopus.png", "Polvo", R.drawable.chat_avatar_octopus),
    ChatAvatarOption("owl.png", "Coruja", R.drawable.chat_avatar_owl),
    ChatAvatarOption("star-cloud.png", "Nuvem estrela", R.drawable.chat_avatar_star_cloud),
    ChatAvatarOption("tiger.png", "Tigre", R.drawable.chat_avatar_tiger),
    ChatAvatarOption("unicorn.png", "Unicórnio", R.drawable.chat_avatar_unicorn),
    ChatAvatarOption("whale.png", "Baleia", R.drawable.chat_avatar_whale),
)

fun chatAvatar(key: String?): ChatAvatarOption =
    ChatAvatarOptions.firstOrNull { it.key == key } ?: ChatAvatarOptions.first()

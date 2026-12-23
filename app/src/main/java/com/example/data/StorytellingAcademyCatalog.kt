package com.example.data

/**
 * Interactive Storytelling Academy catalog (P1 starter experience) plus
 * honest phased roadmap for remaining Meeba Speak academies (no fake/dead buttons).
 */
data class StorytellingActivity(
    val id: String,
    val title: String,
    val titleHindi: String,
    val shortDescription: String,
    val targetSkill: String,
    val objective: String,
    val whyItMatters: String,
    val instructions: String,
    val instructionsHindi: String,
    val examplePrompt: String,
    val prepTips: List<String>,
    val sampleStructure: List<String>,
    val guidingQuestions: List<String>,
    val rubricId: String,
    val supportedStages: List<CurriculumStageConfig.CurriculumStage>,
    val estimatedMinutes: Int
)

data class AcademyRoadmapItem(
    val id: String,
    val name: String,
    val nameHindi: String,
    val summary: String,
    val stageRange: String,
    val status: AcademyStatus
)

enum class AcademyStatus(val label: String) {
    LIVE("Interactive Now"),
    STUDIO_LINKED("Use in Coach / Studio"),
    ROADMAP("Coming Soon")
}

object StorytellingAcademyCatalog {

    val activities: List<StorytellingActivity> = listOf(
        StorytellingActivity(
            id = "ST-01",
            title = "Picture Storytelling",
            titleHindi = "चित्र से कहानी",
            shortDescription = "Look around or picture a sunny park scene and tell what happens next.",
            targetSkill = "Story Sequencing",
            objective = "Share a simple beginning, middle, and happy ending in your own words.",
            whyItMatters = "Organising events clearly helps listeners picture your ideas with joy.",
            instructions = "Imagine a bright morning in a park with a stray puppy, a red ball, and a gentle rain cloud. Tell the story in 3 short parts.",
            instructionsHindi = "एक चमकदार सुबह पार्क की कल्पना करें जहाँ एक प्यारा पिल्ला, एक लाल गेंद और एक छोटा बादल है। अपनी कहानी तीन छोटे हिस्सों में सुनाएँ।",
            examplePrompt = "First, the puppy chased the red ball near the bench. Then a playful cloud sprinkled raindrops. Finally, they found a cozy tree to wait together!",
            prepTips = listOf("Picture who is there first", "Pick one surprising moment", "Think of a gentle ending"),
            sampleStructure = listOf("First… / पहले…", "Then… / फिर…", "At the end… / अंत में…"),
            guidingQuestions = listOf("Who starts the story?", "What changes in the middle?", "How does everyone feel at the end?"),
            rubricId = "RUB-SB-02",
            supportedStages = listOf(
                CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS,
                CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS
            ),
            estimatedMinutes = 6
        ),
        StorytellingActivity(
            id = "ST-02",
            title = "Complete the Story",
            titleHindi = "कहानी पूरी करो",
            shortDescription = "Listen to a fun opening line and invent your very own twist and ending.",
            targetSkill = "Relevance of Ideas",
            objective = "Add at least two creative ideas that connect naturally to the opening.",
            whyItMatters = "Thinking on your feet builds calm confidence when speaking out loud.",
            instructions = "Continue this story: 'When Aarav opened his tiffin box, instead of roti he found a tiny golden key and a note…'",
            instructionsHindi = "इस कहानी को आगे बढ़ाएँ: 'जब आरव ने अपना टिफ़िन बॉक्स खोला, तो रोटी की जगह उसे एक छोटी सुनहरी चाबी और एक पर्ची मिली…'",
            examplePrompt = "The note said the key opened the school library's secret garden door where talking books lived.",
            prepTips = listOf("Decide what the note says", "Think where the key leads", "Keep it kind and surprising"),
            sampleStructure = listOf("What the note said", "Where they went next", "What they discovered"),
            guidingQuestions = listOf("What was written on the note?", "Did anyone help look?", "What happened after turning the key?"),
            rubricId = "RUB-SB-02",
            supportedStages = CurriculumStageConfig.CurriculumStage.entries,
            estimatedMinutes = 7
        ),
        StorytellingActivity(
            id = "ST-03",
            title = "Story Sequencing",
            titleHindi = "सही क्रम में सुनाओ",
            shortDescription = "Put three everyday moments in order and connect them with smooth words.",
            targetSkill = "Story Sequencing",
            objective = "Use clear linking words like First, Next, Because, and Finally.",
            whyItMatters = "Clear order keeps your listener right beside you from start to finish.",
            instructions = "Tell the story of making chai, lemonade, or a sandwich in the right order—without skipping the funny mistake in the middle!",
            instructionsHindi = "नींबू पानी, चाय या सैंडविच बनाने की कहानी सही क्रम में सुनाएँ—और बीच की कोई मज़ेदार गलती भी जोड़ें!",
            examplePrompt = "First I squeezed two lemons. Next I accidentally added a pinch of salt too early! Finally we tasted it and laughed together.",
            prepTips = listOf("Count 3 steps on your fingers", "Use 'First', 'Next', 'Finally'", "Add one detail about taste or smell"),
            sampleStructure = listOf("Step 1 (Setup)", "Step 2 (Action or twist)", "Step 3 (Result)"),
            guidingQuestions = listOf("What must happen first?", "What went differently?", "How did it turn out?"),
            rubricId = "RUB-EE-02",
            supportedStages = listOf(
                CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS,
                CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS
            ),
            estimatedMinutes = 6
        ),
        StorytellingActivity(
            id = "ST-04",
            title = "Describe an Object",
            titleHindi = "किसी चीज़ के बारे में बताओ",
            shortDescription = "Pick one real object near you and paint a picture using your words.",
            targetSkill = "Clear Explanation",
            objective = "Describe look, feel, use, and why the object matters without naming it first.",
            whyItMatters = "Rich, simple details make everyday speaking vivid and easy to understand.",
            instructions = "Pick a favourite object within arm's reach (like a steel bottle, crayon, or book). Describe its colour, shape, texture, and what it helps you do.",
            instructionsHindi = "अपने पास रखी किसी एक चीज़ को चुनें और उसका रंग, आकार, बनावट और काम साफ शब्दों में बताएँ।",
            examplePrompt = "It is smooth, bright blue, and keeps water cool during cricket breaks. I carry it everywhere in my bag.",
            prepTips = listOf("Notice its colour and shape", "How does it feel in your hand?", "Why do you like it?"),
            sampleStructure = listOf("Look & feel", "What it does", "Why I chose it"),
            guidingQuestions = listOf("What colour is it?", "When do you use it most?", "Does it make a sound?"),
            rubricId = "RUB-EE-01",
            supportedStages = CurriculumStageConfig.CurriculumStage.entries,
            estimatedMinutes = 5
        ),
        StorytellingActivity(
            id = "ST-05",
            title = "Create a Character",
            titleHindi = "नया किरदार बनाओ",
            shortDescription = "Invent a friendly hero with one superpower, one quirk, and a big goal.",
            targetSkill = "Vocabulary",
            objective = "Bring an imaginary character to life using vivid, expressive describing words.",
            whyItMatters = "Strong characters make stories memorable for any audience.",
            instructions = "Invent an original character—a clever squirrel, a space chef, or a shy robot. Tell us their name, what makes them special, and one tiny problem they solve.",
            instructionsHindi = "एक अनोखा किरदार बनाएँ—जैसे समझदार गिलहरी या अंतरिक्ष का बावर्ची। उसका नाम, खासियत और उसकी मदद करने की कहानी बताएँ।",
            examplePrompt = "Meet Captain Mango, a cheerful squirrel who can hear whispers from trees and always forgets where she hid her helmet.",
            prepTips = listOf("Pick a fun name", "Give one strength and one funny habit", "Choose a kind goal"),
            sampleStructure = listOf("Name & look", "Special talent", "One funny moment"),
            guidingQuestions = listOf("What does your character love doing?", "What makes them laugh?", "How do they help friends?"),
            rubricId = "RUB-SB-02",
            supportedStages = CurriculumStageConfig.CurriculumStage.entries,
            estimatedMinutes = 8
        ),
        StorytellingActivity(
            id = "ST-06",
            title = "Three-Picture Story",
            titleHindi = "तीन चित्र की कहानी",
            shortDescription = "Connect three simple mental snapshots: a rainy window, paper boats, and a rainbow.",
            targetSkill = "Cause & Effect",
            objective = "Explain how each scene causes the next scene naturally.",
            whyItMatters = "Connecting ideas with 'because' and 'so' makes explanations smarter and smoother.",
            instructions = "Build a short story connecting these 3 scenes: (1) dark monsoon clouds, (2) a bright paper boat racing in a puddle, (3) a glowing rainbow over rooftops.",
            instructionsHindi = "इन तीन दृश्यों को जोड़कर एक छोटी कहानी बनाएँ: (1) काले मानसून बादल, (2) कागज़ की नाव, (3) छतों के ऊपर इंद्रधनुष।",
            examplePrompt = "Because the monsoon clouds burst open, puddles filled the lane. So we folded paper boats and watched them race until a rainbow appeared!",
            prepTips = listOf("Connect scene 1 to 2 using 'so'", "Add a feeling or sound word", "Pause gently between scenes"),
            sampleStructure = listOf("Scene 1: Clouds arrive", "Scene 2: Boats race", "Scene 3: Rainbow appears"),
            guidingQuestions = listOf("What changed after the rain started?", "Who watched the boat?", "What was the sky like after?"),
            rubricId = "RUB-SB-03",
            supportedStages = listOf(
                CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS,
                CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS
            ),
            estimatedMinutes = 8
        ),
        StorytellingActivity(
            id = "ST-07",
            title = "Describe a Memorable Day",
            titleHindi = "एक यादगार दिन",
            shortDescription = "Retell a small happy memory—a festival, match, or rainy evening—with feeling.",
            targetSkill = "Audience Awareness",
            objective = "Share a personal moment in chronological order with one sensory detail.",
            whyItMatters = "Genuine personal stories connect emotionally with listeners of every age.",
            instructions = "Share one memorable day from home, school, or a trip. Tell us who was there, the best sound or taste of that day, and why you still smile remembering it.",
            instructionsHindi = "घर, स्कूल या किसी यात्रा का एक यादगार दिन सुनाएँ। बताएँ कि वहाँ कौन था और सबसे अच्छी बात क्या थी।",
            examplePrompt = "During Diwali evening, the smell of marigold flowers filled our balcony. My favourite part was lighting diyas beside my grandmother.",
            prepTips = listOf("Pick one small moment, not the whole year", "Share a sound, smell, or colour", "End with one feeling word"),
            sampleStructure = listOf("When & where", "Best moment detail", "Why I remember it"),
            guidingQuestions = listOf("What stood out most?", "How did that moment feel?", "What would you tell a friend about it?"),
            rubricId = "RUB-SB-01",
            supportedStages = CurriculumStageConfig.CurriculumStage.entries,
            estimatedMinutes = 8
        ),
        StorytellingActivity(
            id = "ST-08",
            title = "Imagine & Explain",
            titleHindi = "कल्पना करो और समझाओ",
            shortDescription = "Pitch one imaginative idea—like a flying bicycle or a quiet classroom corner—and explain why it helps.",
            targetSkill = "Opinion with Example",
            objective = "State a clear main idea backed by two thoughtful reasons or examples.",
            whyItMatters = "Blending imagination with clear reasoning prepares you for presentations and leadership.",
            instructions = "If you could invent one helpful thing for your school or neighbourhood, what would it be? Explain what it does and give two reasons people would love it.",
            instructionsHindi = "अगर आप अपने स्कूल या मोहल्ले के लिए एक उपयोगी चीज़ बना सकें, तो वह क्या होगी? दो कारण बताएँ कि लोग इसे क्यों पसंद करेंगे।",
            examplePrompt = "I would design a solar book-cart that rolls into parks on Sundays because kids can read under trees and share stories together.",
            prepTips = listOf("Name your idea in one crisp sentence", "Give two clear 'because' reasons", "Close with who it helps most"),
            sampleStructure = listOf("Big idea", "Reason 1 + example", "Reason 2 + who benefits"),
            guidingQuestions = listOf("What problem does it solve?", "Who uses it first?", "How would you test it?"),
            rubricId = "RUB-CV-03",
            supportedStages = listOf(
                CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS,
                CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS,
                CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS
            ),
            estimatedMinutes = 10
        )
    )

    fun activitiesForStage(stage: CurriculumStageConfig.CurriculumStage): List<StorytellingActivity> {
        val exact = activities.filter { stage in it.supportedStages }
        return exact.ifEmpty { activities }
    }

    val roadmap: List<AcademyRoadmapItem> = listOf(
        AcademyRoadmapItem(
            id = "AC-STORY",
            name = "Storytelling Academy",
            nameHindi = "कहानी अकादमी",
            summary = "8 interactive bilingual storytelling missions with real voice recording & gentle feedback.",
            stageRange = "Ages 4–18",
            status = AcademyStatus.LIVE
        ),
        AcademyRoadmapItem(
            id = "AC-VOICE",
            name = "Everyday Voice Lab",
            nameHindi = "रोज़मर्रा की आवाज़",
            summary = "Real-world introductions, polite explanations, and calm speaking rhythm.",
            stageRange = "Ages 4–18",
            status = AcademyStatus.STUDIO_LINKED
        ),
        AcademyRoadmapItem(
            id = "AC-BILINGUAL",
            name = "Bilingual Bridge Academy",
            nameHindi = "द्विभाषी सेतु",
            summary = "Celebrate switching comfortably between Hindi and English without hesitation.",
            stageRange = "Ages 4–18",
            status = AcademyStatus.STUDIO_LINKED
        ),
        AcademyRoadmapItem(
            id = "AC-CURIOUS",
            name = "Curious Questions Studio",
            nameHindi = "जिज्ञासा स्टूडियो",
            summary = "Ask 'why' and 'what if' questions with active listening games.",
            stageRange = "Ages 4–14",
            status = AcademyStatus.STUDIO_LINKED
        ),
        AcademyRoadmapItem(
            id = "AC-CONV",
            name = "Conversation Practice",
            nameHindi = "बातचीत अभ्यास",
            summary = "Turn-taking dialogues with gentle coach prompts (one question at a time).",
            stageRange = "Ages 7–18",
            status = AcademyStatus.STUDIO_LINKED
        ),
        AcademyRoadmapItem(
            id = "AC-IMPROMPTU",
            name = "Impromptu Speaking",
            nameHindi = "तुरंत बोलने का अभ्यास",
            summary = "Quick 30-to-60 second spark prompts with light thinking timers.",
            stageRange = "Ages 11–18",
            status = AcademyStatus.ROADMAP
        ),
        AcademyRoadmapItem(
            id = "AC-DEBATE",
            name = "Debate & Dialogue Forum",
            nameHindi = "संवाद मंच",
            summary = "Respectful two-sided viewpoints grounded in everyday examples.",
            stageRange = "Ages 11–18",
            status = AcademyStatus.ROADMAP
        ),
        AcademyRoadmapItem(
            id = "AC-PRESENT",
            name = "Presentation Practice",
            nameHindi = "प्रस्तुति अभ्यास",
            summary = "Hook, key points, visual cues, and calm closing practice.",
            stageRange = "Ages 11–18",
            status = AcademyStatus.ROADMAP
        ),
        AcademyRoadmapItem(
            id = "AC-INTERVIEW",
            name = "Interview Practice",
            nameHindi = "साक्षात्कार अभ्यास",
            summary = "Clear self-introductions and reflective answers for school or college.",
            stageRange = "Ages 15–18",
            status = AcademyStatus.ROADMAP
        ),
        AcademyRoadmapItem(
            id = "AC-LEADER",
            name = "Leadership Communication",
            nameHindi = "नेतृत्व संवाद",
            summary = "Group facilitation, empathy, and inspiring short talks.",
            stageRange = "Ages 15–18",
            status = AcademyStatus.ROADMAP
        )
    )
}

(ns clanim.plugin.hanzi-lessons
  "100 Chinese character lessons: pictographs (a drawing of the thing, then
  the character) and compounds (parts that combine into a new meaning).

  Drawings are compact data in a box from -1.5 to 1.5 (y up):
    [:line a b] [:path pts] [:curve pts] (smooth) [:closed pts] [:fill pts]
    [:circle c r] [:disc c r] [:ellipse c w h] [:arc c r from-deg to-deg] [:rect c w h]")

(def pictographs
  [{:char "日" :pinyin "rì" :meaning "sun" :pic [[:circle [0 0] 1.2] [:disc [0 0] 0.2]]}
   {:char "月" :pinyin "yuè" :meaning "moon" :pic [[:arc [0 0] 1.2 70 290] [:curve [[0.41 1.13] [-0.3 0.6] [-0.5 0] [-0.3 -0.6] [0.41 -1.13]]]]}
   {:char "山" :pinyin "shān" :meaning "mountain" :pic [[:path [[-1.5 -1] [-0.9 0.1] [-0.5 -0.4] [0 1.2] [0.5 -0.4] [0.9 0.1] [1.5 -1]]] [:line [-1.5 -1] [1.5 -1]]]}
   {:char "水" :pinyin "shuǐ" :meaning "water" :pic [[:curve [[0 1.4] [0.25 0.7] [-0.25 0] [0.25 -0.7] [0 -1.4]]] [:curve [[-0.8 0.9] [-0.6 0.4] [-0.9 -0.1] [-0.7 -0.6]]] [:curve [[0.8 0.9] [0.6 0.4] [0.9 -0.1] [0.7 -0.6]]]]}
   {:char "火" :pinyin "huǒ" :meaning "fire" :pic [[:curve [[-1 -1] [-1.1 0] [-0.6 0.5] [-0.4 0] [0 1.4] [0.4 0] [0.6 0.5] [1.1 0] [1 -1] [-1 -1]]] [:curve [[-0.3 -1] [0 0.2] [0.3 -1]]]]}
   {:char "木" :pinyin "mù" :meaning "tree" :pic [[:line [0 -1.3] [0 1.3]] [:line [-1.3 0.5] [1.3 0.5]] [:path [[0 0.3] [-1.1 -0.9]]] [:path [[0 0.3] [1.1 -0.9]]] [:path [[0 -1.3] [-0.5 -1.6]]] [:path [[0 -1.3] [0.5 -1.6]]]]}
   {:char "人" :pinyin "rén" :meaning "person" :pic [[:circle [0.15 1.1] 0.35] [:path [[0.15 0.75] [0 0.1] [-0.9 -1.2]]] [:path [[0 0.1] [0.9 -1.2]]]]}
   {:char "口" :pinyin "kǒu" :meaning "mouth" :pic [[:ellipse [0 0] 2.4 1.2] [:curve [[-1 0] [-0.5 0.2] [0 0.25] [0.5 0.2] [1 0]]]]}
   {:char "目" :pinyin "mù" :meaning "eye" :pic [[:ellipse [0 0] 3 1.6] [:circle [0 0] 0.5] [:disc [0 0] 0.18]]}
   {:char "耳" :pinyin "ěr" :meaning "ear" :pic [[:curve [[-0.3 -1.2] [0.6 -0.9] [0.9 0.3] [0.4 1.3] [-0.4 1.1] [-0.6 0.3]]] [:curve [[-0.1 0.5] [0.3 0.3] [0.2 -0.3] [-0.2 -0.5]]]]}
   {:char "手" :pinyin "shǒu" :meaning "hand" :pic [[:closed [[-0.7 -1.3] [0.7 -1.3] [0.8 -0.1] [-0.8 -0.1]]] [:line [-0.7 -0.1] [-0.9 1]] [:line [-0.3 -0.1] [-0.35 1.3]] [:line [0.1 -0.1] [0.15 1.35]] [:line [0.5 -0.1] [0.65 1.1]] [:line [0.8 -0.5] [1.4 0.1]]]}
   {:char "足" :pinyin "zú" :meaning "foot" :pic [[:circle [0 1] 0.4] [:line [0 0.6] [0 -0.9]] [:closed [[-0.2 -0.9] [0.2 -0.9] [1.2 -1.2] [1.2 -1.4] [-0.2 -1.4]]]]}
   {:char "心" :pinyin "xīn" :meaning "heart" :pic [[:curve [[0 -1.3] [-1.2 0] [-0.8 1] [0 0.6] [0.8 1] [1.2 0] [0 -1.3]]]]}
   {:char "女" :pinyin "nǚ" :meaning "woman" :pic [[:circle [0 1.1] 0.3] [:path [[0 0.8] [-0.2 -0.2] [-0.9 -1.2] [0.6 -1.2]]] [:path [[-0.9 0.3] [0.2 0] [0.9 0.5]]]]}
   {:char "子" :pinyin "zǐ" :meaning "child" :pic [[:circle [0 0.9] 0.5] [:line [-1.1 0.1] [1.1 0.3]] [:curve [[0 0.4] [0.1 -0.4] [-0.1 -1] [-0.5 -1.3]]]]}
   {:char "大" :pinyin "dà" :meaning "big" :pic [[:circle [0 1.15] 0.3] [:line [-1.4 0.4] [1.4 0.4]] [:line [0 0.85] [0 -0.2]] [:path [[0 -0.2] [-0.9 -1.4]]] [:path [[0 -0.2] [0.9 -1.4]]]]}
   {:char "小" :pinyin "xiǎo" :meaning "small" :pic [[:disc [0 0.6] 0.22] [:disc [-0.8 -0.2] 0.18] [:disc [0.8 -0.2] 0.18] [:disc [0 -0.8] 0.14]]}
   {:char "上" :pinyin "shàng" :meaning "up" :pic [[:line [-1.3 -0.6] [1.3 -0.6]] [:line [0 -0.2] [0 0.9]] [:disc [0 1.2] 0.15]]}
   {:char "下" :pinyin "xià" :meaning "down" :pic [[:line [-1.3 0.6] [1.3 0.6]] [:line [0 0.2] [0 -0.9]] [:disc [0 -1.2] 0.15]]}
   {:char "中" :pinyin "zhōng" :meaning "middle" :pic [[:line [0 -1.4] [0 1.4]] [:ellipse [0 0] 1.6 0.9] [:path [[0 1.4] [0.6 1.2] [0 1]]]]}
   {:char "天" :pinyin "tiān" :meaning "sky" :pic [[:circle [0 1.05] 0.45] [:line [-1.3 0.3] [1.3 0.3]] [:line [0 0.6] [0 -0.3]] [:path [[0 -0.3] [-0.9 -1.4]]] [:path [[0 -0.3] [0.9 -1.4]]]]}
   {:char "田" :pinyin "tián" :meaning "field" :pic [[:rect [0 0] 2.4 2.4] [:line [0 -1.2] [0 1.2]] [:line [-1.2 0] [1.2 0]]]}
   {:char "雨" :pinyin "yǔ" :meaning "rain" :pic [[:line [-1.4 1.3] [1.4 1.3]] [:arc [0 0.3] 1.3 0 180] [:disc [-0.6 -0.3] 0.12] [:disc [0.6 -0.3] 0.12] [:disc [-0.6 -0.9] 0.12] [:disc [0.6 -0.9] 0.12] [:disc [0 -0.6] 0.12]]}
   {:char "云" :pinyin "yún" :meaning "cloud" :pic [[:line [-1 1] [1 1]] [:curve [[-1 0.3] [0.6 0.4] [0.6 -0.5] [-0.2 -0.4] [-0.2 0] [0.2 -0.1]]]]}
   {:char "石" :pinyin "shí" :meaning "stone" :pic [[:path [[-1.4 1.2] [1.4 1.2] [-0.4 0.4]]] [:closed [[-0.6 -1.3] [0.9 -1.3] [1.1 -0.4] [0.4 0] [-0.6 -0.2]]]]}
   {:char "土" :pinyin "tǔ" :meaning "earth" :pic [[:line [-1.4 -1] [1.4 -1]] [:curve [[-0.6 -1] [-0.5 0] [0 0.9] [0.5 0] [0.6 -1]]]]}
   {:char "门" :pinyin "mén" :meaning "door" :pic [[:rect [-0.65 0] 1.1 2.6] [:rect [0.65 0] 1.1 2.6] [:disc [-0.25 0] 0.08] [:disc [0.25 0] 0.08]]}
   {:char "马" :pinyin "mǎ" :meaning "horse" :pic [[:curve [[-1 0.4] [0.5 0.5] [1 1.2] [1.4 1.1] [1.1 0.3]]] [:line [-1 0.4] [-1.3 -0.1]] [:curve [[-1 0.4] [-0.8 -0.2] [0.6 -0.2] [0.9 0.5]]] [:line [-0.7 -0.2] [-0.8 -1.2]] [:line [-0.4 -0.2] [-0.4 -1.2]] [:line [0.4 -0.2] [0.4 -1.2]] [:line [0.7 -0.1] [0.8 -1.2]] [:path [[0.9 1] [0.7 1.3]]]]}
   {:char "牛" :pinyin "niú" :meaning "ox" :pic [[:closed [[-0.5 0.4] [0.5 0.4] [0.35 -1.1] [-0.35 -1.1]]] [:curve [[-0.5 0.4] [-1.2 0.6] [-1.3 1.3]]] [:curve [[0.5 0.4] [1.2 0.6] [1.3 1.3]]] [:disc [-0.2 -0.1] 0.08] [:disc [0.2 -0.1] 0.08]]}
   {:char "羊" :pinyin "yáng" :meaning "sheep" :pic [[:closed [[-0.5 0.4] [0.5 0.4] [0.25 -1.2] [-0.25 -1.2]]] [:curve [[-0.4 0.5] [-1 1] [-1.3 0.4] [-0.9 0.1]]] [:curve [[0.4 0.5] [1 1] [1.3 0.4] [0.9 0.1]]] [:disc [-0.2 -0.1] 0.08] [:disc [0.2 -0.1] 0.08]]}
   {:char "鱼" :pinyin "yú" :meaning "fish" :pic [[:curve [[-1.1 0] [-0.3 0.7] [0.6 0.4] [0.9 0] [0.6 -0.4] [-0.3 -0.7] [-1.1 0]]] [:closed [[0.9 0] [1.5 0.6] [1.5 -0.6]]] [:disc [-0.6 0.1] 0.09] [:curve [[-0.1 0.5] [0.1 0] [-0.1 -0.5]]]]}
   {:char "鸟" :pinyin "niǎo" :meaning "bird" :pic [[:circle [-0.6 0.8] 0.35] [:closed [[-0.95 0.85] [-1.4 0.75] [-0.95 0.65]]] [:curve [[-0.4 0.5] [0.2 0.1] [1.4 0.3] [0.2 -0.4] [-0.6 -0.2] [-0.4 0.5]]] [:line [-0.1 -0.4] [-0.2 -1.2]] [:disc [-0.65 0.85] 0.06]]}
   {:char "虫" :pinyin "chóng" :meaning "insect" :pic [[:closed [[-0.3 1.3] [0.3 1.3] [0 0.7]]] [:curve [[0 0.7] [0.7 0.2] [0 -0.4] [-0.7 -0.9] [0 -1.3] [0.5 -1]]]]}
   {:char "犬" :pinyin "quǎn" :meaning "dog" :pic [[:curve [[-1 0.2] [0 0.3] [0.9 0.2]]] [:circle [1.1 0.5] 0.3] [:path [[1.2 0.75] [1.3 1.05]]] [:curve [[-1 0.2] [-1.3 0.7] [-1.1 1.2]]] [:line [-0.8 0.2] [-0.9 -0.9]] [:line [-0.4 0.25] [-0.4 -0.9]] [:line [0.5 0.25] [0.5 -0.9]] [:line [0.8 0.2] [0.9 -0.9]]]}
   {:char "竹" :pinyin "zhú" :meaning "bamboo" :pic [[:line [-0.6 -1.4] [-0.6 1]] [:line [0.6 -1.4] [0.6 1]] [:path [[-0.6 1] [-1.3 1.3]]] [:path [[-0.6 0.7] [-1.2 0.6]]] [:path [[0.6 1] [1.3 1.3]]] [:path [[0.6 0.7] [1.2 0.6]]] [:line [-0.75 0] [-0.45 0]] [:line [0.45 -0.4] [0.75 -0.4]]]}
   {:char "米" :pinyin "mǐ" :meaning "rice" :pic [[:line [-1.3 0] [1.3 0]] [:line [0 -1.3] [0 1.3]] [:disc [-0.6 0.6] 0.15] [:disc [0.6 0.6] 0.15] [:disc [-0.6 -0.6] 0.15] [:disc [0.6 -0.6] 0.15]]}
   {:char "禾" :pinyin "hé" :meaning "grain" :pic [[:line [0 -1.4] [0 0.9]] [:curve [[0 0.9] [0.5 1.3] [1 0.9] [1.1 0.4]]] [:path [[0 0.2] [-1 -0.5]]] [:path [[0 0.2] [1 -0.5]]] [:line [-0.9 0.5] [0.9 0.5]]]}
   {:char "瓜" :pinyin "guā" :meaning "melon" :pic [[:curve [[-1.4 1.2] [-0.5 1] [0.5 1.2] [1.4 1]]] [:line [0 1.1] [0 0.4]] [:ellipse [0 -0.4] 1.4 1.6] [:curve [[0 0.4] [-0.2 -0.4] [0 -1.2]]]]}
   {:char "刀" :pinyin "dāo" :meaning "knife" :pic [[:closed [[-0.4 1.4] [0.2 1.4] [0.3 -0.6] [-0.6 -1.4] [-0.4 -0.4]]] [:rect [-0.05 1.6] 0.4 0.4]]}
   {:char "弓" :pinyin "gōng" :meaning "bow" :pic [[:arc [-0.6 0] 1.4 -70 70] [:line [-0.12 -1.32] [-0.12 1.32]]]}
   {:char "舟" :pinyin "zhōu" :meaning "boat" :pic [[:closed [[-0.7 1.3] [0.7 1.3] [0.9 -1] [0 -1.4] [-0.9 -1]]] [:line [-0.75 0.5] [0.75 0.5]] [:line [-0.8 -0.3] [0.8 -0.3]]]}
   {:char "车" :pinyin "chē" :meaning "cart" :pic [[:line [-1.4 0] [1.4 0]] [:rect [-1.2 0] 0.3 1.6] [:rect [1.2 0] 0.3 1.6] [:circle [0 0] 0.55] [:line [0 0.55] [0 1.4]]]}
   {:char "网" :pinyin "wǎng" :meaning "net" :pic [[:path [[-1.2 -1.3] [-1.2 1.2] [1.2 1.2] [1.2 -1.3]]] [:line [-1.2 0.9] [0.4 -0.9]] [:line [-0.4 0.9] [1.2 -0.9]] [:line [1.2 0.9] [-0.4 -0.9]] [:line [0.4 0.9] [-1.2 -0.9]]]}
   {:char "井" :pinyin "jǐng" :meaning "well" :pic [[:line [-1.4 0.5] [1.4 0.5]] [:line [-1.4 -0.5] [1.4 -0.5]] [:line [-0.5 1.4] [-0.5 -1.4]] [:line [0.5 1.4] [0.5 -1.4]] [:disc [0 0] 0.15]]}
   {:char "册" :pinyin "cè" :meaning "book" :pic [[:rect [-0.9 0] 0.35 2.4] [:rect [-0.3 0] 0.35 2.4] [:rect [0.3 0] 0.35 2.4] [:rect [0.9 0] 0.35 2.4] [:line [-1.4 0.4] [1.4 0.4]] [:line [-1.4 -0.4] [1.4 -0.4]]]}
   {:char "王" :pinyin "wáng" :meaning "king" :pic [[:line [0 1.3] [0 -0.4]] [:line [-0.8 1.3] [0.8 1.3]] [:curve [[-1.2 -0.4] [-0.6 -1.3] [0.6 -1.3] [1.2 -0.4] [-1.2 -0.4]]]]}
   {:char "玉" :pinyin "yù" :meaning "jade" :pic [[:line [0 1.4] [0 -1.4]] [:ellipse [0 0.8] 1.2 0.35] [:ellipse [0 0] 1.2 0.35] [:ellipse [0 -0.8] 1.2 0.35]]}
   {:char "贝" :pinyin "bèi" :meaning "shell" :pic [[:ellipse [0 0] 1.6 2.6] [:curve [[0 1] [0.15 0] [0 -1]]] [:line [-0.3 0.6] [0 0.6]] [:line [-0.3 0] [0.1 0]] [:line [-0.3 -0.6] [0 -0.6]]]}
   {:char "衣" :pinyin "yī" :meaning "clothes" :pic [[:path [[-0.4 1.2] [0 0.6] [0.4 1.2]]] [:closed [[-0.4 1.2] [-1.4 0.6] [-1.1 0.2] [-0.7 0.4] [-0.8 -1.3] [0.8 -1.3] [0.7 0.4] [1.1 0.2] [1.4 0.6] [0.4 1.2]]]]}
   {:char "巾" :pinyin "jīn" :meaning "cloth" :pic [[:line [-1.3 1.1] [1.3 1.1]] [:line [0 1.4] [0 -1.3]] [:closed [[-0.9 1.1] [0.9 1.1] [0.8 -0.6] [-0.8 -0.6]]]]}
   {:char "力" :pinyin "lì" :meaning "strength" :pic [[:curve [[0.3 1.4] [0.2 0] [-0.2 -0.8] [-0.6 -1.2]]] [:path [[-0.6 -1.2] [0.7 -1.3]]] [:line [0.25 0.6] [1 0.9]]]}
   {:char "戈" :pinyin "gē" :meaning "dagger-axe" :pic [[:line [-1 -1.4] [0.7 1.4]] [:closed [[0.2 0.6] [1.3 0.9] [1.4 0.5] [0.1 0.3]]] [:line [-0.6 -0.7] [0.2 -1]]]}
   {:char "矢" :pinyin "shǐ" :meaning "arrow" :pic [[:line [0 -1.3] [0 1]] [:closed [[0 1.5] [-0.35 1] [0.35 1]]] [:path [[0 -0.9] [-0.4 -1.4]]] [:path [[0 -0.9] [0.4 -1.4]]] [:path [[0 -0.6] [-0.4 -1.1]]] [:path [[0 -0.6] [0.4 -1.1]]]]}
   {:char "皿" :pinyin "mǐn" :meaning "dish" :pic [[:arc [0 0.2] 1.2 180 360] [:line [-1.3 0.2] [1.3 0.2]] [:line [0 -1] [0 -1.3]] [:line [-0.6 -1.3] [0.6 -1.3]]]}
   {:char "豆" :pinyin "dòu" :meaning "bean (vessel)" :pic [[:line [-0.6 1.3] [0.6 1.3]] [:arc [0 0.6] 0.9 180 360] [:line [-0.9 0.6] [0.9 0.6]] [:line [0 -0.3] [0 -1]] [:line [-0.8 -1.2] [0.8 -1.2]] [:line [-0.4 -1] [0.4 -1]]]}
   {:char "鼎" :pinyin "dǐng" :meaning "cauldron" :pic [[:arc [0 0.4] 1.1 180 360] [:line [-1.1 0.4] [1.1 0.4]] [:path [[-0.7 0.4] [-0.7 0.9] [-0.4 0.9] [-0.4 0.4]]] [:path [[0.4 0.4] [0.4 0.9] [0.7 0.9] [0.7 0.4]]] [:line [-0.6 -0.5] [-0.8 -1.3]] [:line [0 -0.7] [0 -1.3]] [:line [0.6 -0.5] [0.8 -1.3]]]}
   {:char "龟" :pinyin "guī" :meaning "turtle" :pic [[:ellipse [0 0] 1.8 2.2] [:circle [0 1.35] 0.25] [:line [-0.9 0] [0.9 0]] [:line [0 -1.1] [0 1.1]] [:path [[-0.8 0.6] [-1.3 0.9]]] [:path [[0.8 0.6] [1.3 0.9]]] [:path [[-0.8 -0.6] [-1.3 -0.9]]] [:path [[0.8 -0.6] [1.3 -0.9]]]]}
   {:char "象" :pinyin "xiàng" :meaning "elephant" :pic [[:curve [[-1.2 0.6] [0 0.9] [0.9 0.6] [1 0]]] [:curve [[1 0.6] [1.4 0.2] [1.3 -0.6] [1.1 -0.9]]] [:line [-1.2 0.6] [-1.2 -0.2]] [:line [-1.2 -0.2] [0.9 -0.2]] [:line [-1 -0.2] [-1 -1.2]] [:line [-0.5 -0.2] [-0.5 -1.2]] [:line [0.3 -0.2] [0.3 -1.2]] [:line [0.8 -0.2] [0.8 -1.2]] [:disc [0.8 0.4] 0.08]]}
   {:char "鹿" :pinyin "lù" :meaning "deer" :pic [[:circle [0.9 0.6] 0.3] [:path [[0.8 0.9] [0.6 1.3] [0.4 1.5]]] [:path [[0.6 1.3] [0.8 1.5]]] [:path [[1 0.9] [1.2 1.3] [1.4 1.5]]] [:path [[1.2 1.3] [1 1.5]]] [:line [0.7 0.4] [-0.9 0.2]] [:line [-0.9 0.2] [-1 -1]] [:line [-0.6 0.2] [-0.6 -1]] [:line [0.3 0.3] [0.3 -1]] [:line [0.6 0.35] [0.7 -1]] [:line [-0.9 -0.1] [0.6 0]]]}
   {:char "虎" :pinyin "hǔ" :meaning "tiger" :pic [[:curve [[-1.2 0.3] [0 0.5] [1 0.3]]] [:circle [1.1 0.55] 0.35] [:path [[1.45 0.45] [1.2 0.35] [1.45 0.25]]] [:curve [[-1.2 0.3] [-1.5 0.8] [-1.2 1.2]]] [:line [-1.2 -0.2] [1 -0.2]] [:line [-1.2 0.3] [-1.2 -0.2]] [:line [-1 -0.2] [-1.1 -1]] [:line [-0.6 -0.2] [-0.6 -1]] [:line [0.4 -0.2] [0.4 -1]] [:line [0.8 -0.2] [0.9 -1]] [:line [-0.5 0.45] [-0.3 -0.2]] [:line [0 0.5] [0.2 -0.2]] [:line [0.5 0.45] [0.6 -0.2]]]}
   {:char "龙" :pinyin "lóng" :meaning "dragon" :pic [[:curve [[1 1] [0.4 0.6] [0.8 0] [-0.2 -0.4] [0.4 -1] [-0.6 -1.3] [-1.3 -0.9]]] [:closed [[1 1] [1.5 0.8] [1.4 1.2]]] [:path [[1.1 1.15] [0.9 1.5]]] [:path [[1.3 1.2] [1.3 1.55]]] [:disc [1.15 1] 0.06]]}
   {:char "燕" :pinyin "yàn" :meaning "swallow" :pic [[:circle [0 1] 0.3] [:curve [[0 0.7] [0.1 0] [0 -0.6]]] [:curve [[-0.05 0.4] [-0.8 0.7] [-1.5 0.3]]] [:curve [[0.05 0.4] [0.8 0.7] [1.5 0.3]]] [:path [[0 -0.6] [-0.5 -1.4]]] [:path [[0 -0.6] [0.5 -1.4]]]]}
   {:char "角" :pinyin "jiǎo" :meaning "horn" :pic [[:curve [[-0.6 -1.3] [-0.7 0] [-0.2 1] [0.6 1.4]]] [:curve [[0.6 -1.3] [0.5 0] [0.4 0.8] [0.6 1.4]]] [:line [-0.6 -1.3] [0.6 -1.3]] [:line [-0.65 -0.5] [0.55 -0.5]] [:line [-0.55 0.2] [0.48 0.2]]]}
   {:char "毛" :pinyin "máo" :meaning "hair" :pic [[:curve [[0 -1.4] [0.1 0] [0 1.2] [-0.3 1.4]]] [:path [[0.05 0.8] [-0.9 1]]] [:path [[0.05 0.8] [0.9 1]]] [:path [[0.08 0.2] [-1 0.4]]] [:path [[0.08 0.2] [1 0.4]]] [:path [[0.06 -0.4] [-1.1 -0.2]]] [:path [[0.06 -0.4] [1.1 -0.2]]]]}
   {:char "羽" :pinyin "yǔ" :meaning "feather" :pic [[:curve [[-0.6 -1.3] [-0.5 0] [-0.6 1.3]]] [:curve [[-0.55 1] [-1.2 0.4] [-0.55 -0.9]]] [:curve [[0.6 -1.3] [0.7 0] [0.6 1.3]]] [:curve [[0.65 1] [0 0.4] [0.65 -0.9]]]]}
   {:char "齿" :pinyin "chǐ" :meaning "tooth" :pic [[:rect [0 0] 2.6 2] [:path [[-1.3 0.6] [-0.9 0.1] [-0.4 0.6] [0 0.1] [0.4 0.6] [0.9 0.1] [1.3 0.6]]] [:path [[-1.3 -0.6] [-0.9 -0.1] [-0.4 -0.6] [0 -0.1] [0.4 -0.6] [0.9 -0.1] [1.3 -0.6]]]]}
   {:char "自" :pinyin "zì" :meaning "self (nose)" :pic [[:curve [[-0.2 1.3] [-0.3 0.3] [-0.9 -0.5] [-0.6 -0.9] [0 -0.7] [0.6 -0.9] [0.9 -0.5] [0.3 0.3] [0.2 1.3]]] [:disc [-0.35 -0.6] 0.1] [:disc [0.35 -0.6] 0.1]]}
   {:char "首" :pinyin "shǒu" :meaning "head" :pic [[:circle [0 -0.2] 1] [:path [[-0.6 0.7] [-0.8 1.4]]] [:path [[0 0.8] [0 1.5]]] [:path [[0.6 0.7] [0.8 1.4]]] [:ellipse [0.1 -0.1] 0.7 0.35] [:disc [0.1 -0.1] 0.1]]}
   {:char "面" :pinyin "miàn" :meaning "face" :pic [[:rect [0 0] 2.4 2.6] [:ellipse [0 0.3] 1.2 0.6] [:disc [0 0.3] 0.15] [:line [-0.5 -0.6] [0.5 -0.6]]]}
   {:char "舌" :pinyin "shé" :meaning "tongue" :pic [[:arc [0 -0.6] 1 180 360] [:line [-1 -0.6] [1 -0.6]] [:curve [[-0.25 -0.6] [-0.3 0.4] [0 0.7] [0.3 0.4] [0.25 -0.6]]] [:path [[0 0.7] [-0.3 1.3]]] [:path [[0 0.7] [0.3 1.3]]]]}
   {:char "牙" :pinyin "yá" :meaning "tusk" :pic [[:path [[-1 1] [0.3 1] [0.3 0.2] [-1 0.2]]] [:path [[1 -1] [-0.3 -1] [-0.3 -0.2] [1 -0.2]]] [:line [0.3 0.6] [1 0.6]] [:line [-0.3 -0.6] [-1 -0.6]]]}
   {:char "骨" :pinyin "gǔ" :meaning "bone" :pic [[:line [-0.9 0] [0.9 0]] [:line [-0.9 0.15] [0.9 0.15]] [:circle [-1.1 0.35] 0.28] [:circle [-1.1 -0.2] 0.28] [:circle [1.1 0.35] 0.28] [:circle [1.1 -0.2] 0.28]]}
   {:char "肉" :pinyin "ròu" :meaning "meat" :pic [[:curve [[-1.2 -1] [-1.3 0.6] [0 1.1] [1.3 0.6] [1.2 -1] [-1.2 -1]]] [:curve [[-0.7 0.4] [0 0.1] [0.6 0.5]]] [:curve [[-0.7 -0.4] [0 -0.7] [0.6 -0.3]]]]}
   {:char "血" :pinyin "xuè" :meaning "blood" :pic [[:arc [0 -0.3] 1.1 180 360] [:line [-1.2 -0.3] [1.2 -0.3]] [:line [-0.7 -1.3] [0.7 -1.3]] [:curve [[0 1.4] [-0.35 0.6] [0 0.3] [0.35 0.6] [0 1.4]]]]}
   {:char "身" :pinyin "shēn" :meaning "body" :pic [[:circle [-0.1 1.15] 0.3] [:curve [[-0.1 0.85] [-0.2 0] [-0.2 -1.3]]] [:curve [[-0.15 0.4] [0.9 0.1] [0.8 -0.6] [-0.2 -0.7]]] [:line [-0.2 0.3] [-0.9 -0.2]]]}
   {:char "老" :pinyin "lǎo" :meaning "old" :pic [[:circle [-0.2 1.1] 0.3] [:curve [[-0.2 1.35] [-0.7 1.4] [-1.1 0.9]]] [:curve [[-0.2 0.8] [0 0] [-0.3 -1.3]]] [:line [-0.1 0.3] [0.8 0]] [:line [0.8 0] [0.8 -1.3]] [:path [[-0.25 -0.2] [0.2 -1.3]]]]}
   {:char "母" :pinyin "mǔ" :meaning "mother" :pic [[:circle [0 1.1] 0.3] [:path [[0 0.8] [-0.2 -0.2] [-0.9 -1.2] [0.6 -1.2]]] [:path [[-0.9 0.3] [0.2 0] [0.9 0.5]]] [:disc [-0.1 0.35] 0.1] [:disc [-0.15 -0.35] 0.1]]}
   {:char "夫" :pinyin "fū" :meaning "man" :pic [[:circle [0 1.15] 0.3] [:line [-0.6 1.15] [0.6 1.15]] [:line [-1.3 0.4] [1.3 0.4]] [:line [0 0.85] [0 -0.2]] [:path [[0 -0.2] [-0.9 -1.4]]] [:path [[0 -0.2] [0.9 -1.4]]]]}
   {:char "立" :pinyin "lì" :meaning "stand" :pic [[:circle [0 1.1] 0.3] [:line [-1 0.4] [1 0.4]] [:line [0 0.8] [0 -0.4]] [:path [[0 -0.4] [-0.6 -1.2]]] [:path [[0 -0.4] [0.6 -1.2]]] [:line [-1.4 -1.2] [1.4 -1.2]]]}
   {:char "走" :pinyin "zǒu" :meaning "walk" :pic [[:circle [0.2 1.15] 0.3] [:path [[-0.8 0.9] [0 0.5] [1 0.1]]] [:line [0.1 0.85] [-0.1 -0.2]] [:path [[-0.1 -0.2] [0.8 -0.7] [0.7 -1.3]]] [:path [[-0.1 -0.2] [-0.8 -1.2]]]]}
   {:char "见" :pinyin "jiàn" :meaning "see" :pic [[:ellipse [0 0.8] 1.6 1] [:disc [0 0.8] 0.2] [:path [[-0.3 0.3] [-0.4 -0.6] [-1 -1.3]]] [:path [[0.3 0.3] [0.4 -1] [1.2 -1.2]]]]}
   {:char "一" :pinyin "yī" :meaning "one" :pic [[:rect [0 0] 2.6 0.25]]}
   {:char "二" :pinyin "èr" :meaning "two" :pic [[:rect [0 0.5] 2 0.25] [:rect [0 -0.5] 2.6 0.25]]}
   {:char "三" :pinyin "sān" :meaning "three" :pic [[:rect [0 0.9] 2 0.25] [:rect [0 0] 1.6 0.25] [:rect [0 -0.9] 2.6 0.25]]}
   {:char "川" :pinyin "chuān" :meaning "river" :pic [[:curve [[-1 1.4] [-1.2 0.4] [-0.8 -0.4] [-1 -1.4]]] [:curve [[0 1.4] [-0.2 0.4] [0.2 -0.4] [0 -1.4]]] [:curve [[1 1.4] [0.8 0.4] [1.2 -0.4] [1 -1.4]]]]}
   {:char "泉" :pinyin "quán" :meaning "spring" :pic [[:arc [0 0.4] 1.1 0 180] [:line [-1.1 0.4] [1.1 0.4]] [:curve [[0 0.4] [0.2 -0.3] [-0.2 -0.8] [0 -1.4]]] [:curve [[-0.6 -0.2] [-0.8 -0.7] [-0.6 -1.2]]] [:curve [[0.6 -0.2] [0.8 -0.7] [0.6 -1.2]]]]}
   {:char "冰" :pinyin "bīng" :meaning "ice" :pic [[:closed [[-0.9 1.2] [-0.5 0.2] [-1.3 0.2]]] [:closed [[-0.9 -0.2] [-0.5 -1.2] [-1.3 -1.2]]] [:curve [[0.4 1.4] [0.6 0.7] [0.2 0] [0.6 -0.7] [0.4 -1.4]]]]}
   {:char "电" :pinyin "diàn" :meaning "lightning" :pic [[:path [[0.3 1.4] [-0.4 0.2] [0.3 0.2] [-0.3 -1.4]]] [:curve [[-1.2 0.9] [-0.5 1.3] [0.4 1.4]]] [:curve [[0.6 0.6] [1.2 0.2] [1.1 -0.4]]]]}
   {:char "果" :pinyin "guǒ" :meaning "fruit" :pic [[:circle [0 0.7] 0.7] [:line [-0.7 0.7] [0.7 0.7]] [:line [0 0] [0 1.4]] [:line [0 0] [0 -1.4]] [:path [[0 -0.6] [-1 -1.3]]] [:path [[0 -0.6] [1 -1.3]]]]}
   {:char "草" :pinyin "cǎo" :meaning "grass" :pic [[:line [-1.4 -1.2] [1.4 -1.2]] [:curve [[-0.6 -1.2] [-0.7 0] [-0.4 1]]] [:curve [[-0.65 -0.2] [-1.2 0.1] [-1.3 0.6]]] [:curve [[0.6 -1.2] [0.7 0] [0.4 1]]] [:curve [[0.65 -0.2] [1.2 0.1] [1.3 0.6]]]]}
   {:char "飞" :pinyin "fēi" :meaning "fly" :pic [[:curve [[-1.2 1] [0 1.2] [0.8 0.8] [0.5 -0.2] [0.9 -1.2]]] [:curve [[0.2 0.9] [-0.4 0.4] [-1.2 0.2]]] [:curve [[0.5 0.3] [0 -0.1] [-0.8 -0.4]]]]}
   {:char "鸡" :pinyin "jī" :meaning "chicken" :pic [[:circle [-0.5 0.9] 0.3] [:closed [[-0.8 0.95] [-1.1 0.85] [-0.8 0.75]]] [:path [[-0.6 1.2] [-0.5 1.4] [-0.4 1.2]]] [:curve [[-0.4 0.6] [-0.6 -0.2] [0.3 -0.6] [1 0] [0.8 0.8]]] [:line [-0.1 -0.6] [-0.2 -1.3]] [:line [0.3 -0.6] [0.4 -1.3]]]}])

(def compounds
  [{:char "休" :pinyin "xiū" :meaning "rest" :parts ["人" "木"] :story "a person leaning on a tree"}
   {:char "林" :pinyin "lín" :meaning "grove" :parts ["木" "木"] :story "two trees"}
   {:char "森" :pinyin "sēn" :meaning "forest" :parts ["木" "林"] :story "trees upon trees"}
   {:char "明" :pinyin "míng" :meaning "bright" :parts ["日" "月"] :story "the sun and the moon"}
   {:char "好" :pinyin "hǎo" :meaning "good" :parts ["女" "子"] :story "a mother and her child"}
   {:char "旦" :pinyin "dàn" :meaning "dawn" :parts ["日" "一"] :story "the sun above the horizon"}
   {:char "灭" :pinyin "miè" :meaning "put out" :parts ["一" "火"] :story "a lid over a fire"}
   {:char "囚" :pinyin "qiú" :meaning "prisoner" :parts ["口" "人"] :story "a person inside an enclosure"}
   {:char "从" :pinyin "cóng" :meaning "follow" :parts ["人" "人"] :story "one person behind another"}
   {:char "众" :pinyin "zhòng" :meaning "crowd" :parts ["人" "从"] :story "many people"}
   {:char "尖" :pinyin "jiān" :meaning "pointed" :parts ["小" "大"] :story "small on top, big below"}
   {:char "看" :pinyin "kàn" :meaning "look" :parts ["手" "目"] :story "a hand shading the eyes"}
   {:char "本" :pinyin "běn" :meaning "root" :parts ["木" "一"] :story "a mark at the bottom of a tree"}
   {:char "末" :pinyin "mò" :meaning "tip" :parts ["一" "木"] :story "a mark at the top of a tree"}])

(def all (concat pictographs compounds))
